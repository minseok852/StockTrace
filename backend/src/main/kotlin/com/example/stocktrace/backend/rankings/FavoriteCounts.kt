package com.example.stocktrace.backend.rankings

import com.google.firestore.v1.FirestoreGrpc
import com.google.firestore.v1.ListenRequest
import com.google.firestore.v1.ListenResponse.ResponseTypeCase
import com.google.firestore.v1.StructuredQuery
import com.google.firestore.v1.Target
import com.google.firestore.v1.TargetChange.TargetChangeType
import com.google.protobuf.Timestamp
import io.grpc.ManagedChannelBuilder
import io.grpc.Metadata
import io.grpc.Status
import io.grpc.StatusException
import io.grpc.stub.MetadataUtils
import java.util.concurrent.TimeUnit

/** Keep the last consistent collection-group membership. A resumed Listen returns only changes. */
internal class FirestoreFavoriteCounts(
    private val project: String? = System.getenv("GOOGLE_CLOUD_PROJECT"),
    private val emulatorHost: String? = System.getenv("FIRESTORE_EMULATOR_HOST"),
    private val accessToken: String? = System.getenv("FIRESTORE_ACCESS_TOKEN")
) : AutoCloseable {
    private val database = "projects/$project/databases/(default)"
    private val root = "$database/documents"
    private val names = mutableSetOf<String>()
    private var counts: Map<String, Long> = emptyMap()
    private var readTime: Timestamp? = null
    private val connection = lazy {
        val builder = if (emulatorHost == null) ManagedChannelBuilder.forAddress("firestore.googleapis.com", 443)
            else ManagedChannelBuilder.forTarget(emulatorHost).usePlaintext()
        builder.build()
    }
    private val stub by lazy {
        val token = if (emulatorHost == null) accessToken?.takeIf(String::isNotBlank) ?: throw RankingUnavailable()
            else "owner"
        val headers = Metadata()
        fun header(key: String, value: String) = headers.put(Metadata.Key.of(key, Metadata.ASCII_STRING_MARSHALLER), value)
        header("authorization", "Bearer $token")
        header("google-cloud-resource-prefix", database)
        FirestoreGrpc.newBlockingV2Stub(connection.value)
            .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(headers))
    }
    private val target = Target.newBuilder().setTargetId(1).setQuery(
        Target.QueryTarget.newBuilder().setParent(root).setStructuredQuery(
            StructuredQuery.newBuilder().addFrom(
                StructuredQuery.CollectionSelector.newBuilder().setCollectionId("favorites").setAllDescendants(true)
            )
        )
    ).build()

    @Synchronized fun read(): Map<String, Long> {
        if (project == null || !project.matches(Regex("[a-zA-Z0-9._-]+"))) throw RankingUnavailable()
        try {
            try {
                return catchUp(readTime)
            } catch (e: StatusException) {
                if (readTime == null || e.status.code !in expiredCheckpoint) throw e
            } catch (e: MembershipMismatch) {
                if (readTime == null) throw RankingUnavailable()
            }
            return catchUp(null)
        } catch (_: StatusException) {
            throw RankingUnavailable()
        } catch (_: MembershipMismatch) {
            throw RankingUnavailable()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw RankingUnavailable()
        }
    }

    private fun catchUp(since: Timestamp?): Map<String, Long> {
        val stream = stub.withDeadlineAfter(15, TimeUnit.SECONDS).listen()
        val changes = mutableMapOf<String, Boolean>()
        var replace = since == null
        var size = if (replace) 0 else names.size
        var current = false
        fun change(name: String, present: Boolean) {
            if (!name.startsWith("$root/")) throw RankingUnavailable()
            val before = changes[name] ?: (!replace && name in names)
            if (before != present) size += if (present) 1 else -1
            changes[name] = present
        }
        try {
            val query = if (since == null) target else target.toBuilder().setReadTime(since).build()
            stream.write(ListenRequest.newBuilder().setDatabase(database).setAddTarget(query).build())
            while (true) {
                val event = stream.read() ?: throw RankingUnavailable()
                when (event.responseTypeCase) {
                    ResponseTypeCase.DOCUMENT_CHANGE -> change(event.documentChange.document.name, true)
                    ResponseTypeCase.DOCUMENT_DELETE -> change(event.documentDelete.document, false)
                    ResponseTypeCase.DOCUMENT_REMOVE -> change(event.documentRemove.document, false)
                    ResponseTypeCase.FILTER -> if (size != event.filter.count) throw MembershipMismatch()
                    ResponseTypeCase.TARGET_CHANGE -> {
                        val state = event.targetChange
                        when (state.targetChangeType) {
                            TargetChangeType.REMOVE -> throw Status.fromCodeValue(state.cause.code).asException()
                            TargetChangeType.RESET -> {
                                changes.clear()
                                current = false
                                replace = true
                                size = 0
                            }
                            TargetChangeType.CURRENT -> current = true
                            else -> Unit
                        }
                        if (current && state.hasReadTime()) {
                            publish(changes, replace)
                            readTime = state.readTime
                            return counts
                        }
                    }
                    else -> throw RankingUnavailable()
                }
            }
        } finally {
            stream.cancel("Finished reading favorite counts", null)
        }
    }

    private fun publish(changes: Map<String, Boolean>, replace: Boolean) {
        if (!replace && changes.isEmpty()) return
        val next = if (replace) mutableMapOf() else counts.toMutableMap()
        if (replace) names.clear()
        for ((name, present) in changes) {
            val changed = if (present) names.add(name) else names.remove(name)
            if (!changed) continue
            val path = name.removePrefix("$root/").split('/')
            if (path.size != 4 || path[0] != "users" || path[2] != "favorites") continue
            val code = path[3]
            val count = next.getOrDefault(code, 0L) + if (present) 1 else -1
            if (count == 0L) next.remove(code) else next[code] = count
        }
        counts = next
    }

    override fun close() {
        if (connection.isInitialized()) connection.value.shutdownNow()
    }

    private class MembershipMismatch : Exception()
    private val expiredCheckpoint = setOf(Status.Code.OUT_OF_RANGE, Status.Code.FAILED_PRECONDITION, Status.Code.INVALID_ARGUMENT)
}
