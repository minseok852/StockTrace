package com.example.stocktrace.backend.rankings

import com.google.firestore.v1.*
import com.google.firestore.v1.Target
import com.google.protobuf.Timestamp
import io.grpc.ServerBuilder
import io.grpc.Status
import io.grpc.stub.StreamObserver
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.ConcurrentLinkedQueue

class FavoriteCountsTest {
    private val root = "projects/demo/databases/(default)/documents"
    private val a = "users/A/favorites/005930"
    private val b = "users/B/favorites/005930"
    private val plans = ConcurrentLinkedQueue<(Target, StreamObserver<ListenResponse>) -> Unit>()
    private val requested = ConcurrentLinkedQueue<Long>()

    private fun change(path: String) = ListenResponse.newBuilder().setDocumentChange(
        DocumentChange.newBuilder().setDocument(Document.newBuilder().setName("$root/$path")).addTargetIds(1)
    ).build()
    private fun deleted(path: String) = ListenResponse.newBuilder().setDocumentDelete(
        DocumentDelete.newBuilder().setDocument("$root/$path").addRemovedTargetIds(1)
    ).build()
    private fun state(type: TargetChange.TargetChangeType, time: Long = 0): ListenResponse {
        val builder = TargetChange.newBuilder().setTargetChangeType(type)
        if (time > 0) builder.readTime = Timestamp.newBuilder().setSeconds(time).build()
        return ListenResponse.newBuilder().setTargetChange(builder).build()
    }
    private fun snapshot(time: Long, vararg events: ListenResponse) {
        plans.add { _, out ->
            events.forEach(out::onNext)
            out.onNext(state(TargetChange.TargetChangeType.CURRENT))
            out.onNext(state(TargetChange.TargetChangeType.NO_CHANGE, time))
        }
    }
    private fun withStore(test: (FirestoreFavoriteCounts) -> Unit) {
        val service = object : FirestoreGrpc.FirestoreImplBase() {
            override fun listen(out: StreamObserver<ListenResponse>) = object : StreamObserver<ListenRequest> {
                override fun onNext(request: ListenRequest) {
                    val target = request.addTarget
                    requested.add(target.readTime.seconds)
                    check(request.database == root.removeSuffix("/documents"))
                    check(target.query.parent == root && target.query.structuredQuery.fromList.single().allDescendants)
                    check(target.query.structuredQuery.fromList.single().collectionId == "favorites")
                    plans.remove()(target, out)
                }
                override fun onError(t: Throwable) {}
                override fun onCompleted() = out.onCompleted()
            }
        }
        val server = ServerBuilder.forPort(0).addService(service).build().start()
        try {
            FirestoreFavoriteCounts("demo", "127.0.0.1:${server.port}").use(test)
            assertTrue(plans.isEmpty())
        } finally {
            server.shutdownNow()
        }
    }

    @Test fun unchangedRefreshTransmitsNoDocumentsAndChangesApplyOnce() {
        snapshot(1, change(a), change(a), change("teams/T/favorites/005930"))
        snapshot(2)
        snapshot(3, change(b))
        snapshot(4, deleted(b))
        snapshot(5, deleted(a))
        withStore { store ->
            val first = store.read()
            assertSame(first, store.read())
            assertEquals(mapOf("005930" to 2L), store.read())
            assertEquals(first, store.read())
            assertTrue(store.read().isEmpty())
            assertEquals(mapOf("005930" to 1L), first)
            assertEquals(listOf(0L, 1L, 2L, 3L, 4L), requested.toList())
        }
    }

    @Test fun failedPartialRefreshDoesNotAdvanceCheckpointAndExpiredCheckpointRebuilds() {
        snapshot(1, change(a))
        plans.add { _, out ->
            out.onNext(change(b))
            out.onError(Status.UNAVAILABLE.asRuntimeException())
        }
        snapshot(2, change(b))
        plans.add { _, out -> out.onError(Status.OUT_OF_RANGE.asRuntimeException()) }
        snapshot(4, change(b))
        withStore { store ->
            assertEquals(1L, store.read()["005930"])
            assertThrows(RankingUnavailable::class.java) { store.read() }
            assertEquals(2L, store.read()["005930"])
            assertEquals(1L, store.read()["005930"])
            assertEquals(listOf(0L, 1L, 1L, 2L, 0L), requested.toList())
        }
    }

    @Test fun serverResetAndMismatchedMembershipRebuildWithoutDoubleCounting() {
        snapshot(1, change(a), change(b))
        snapshot(2, state(TargetChange.TargetChangeType.RESET), change(b))
        plans.add { _, out ->
            out.onNext(ListenResponse.newBuilder().setFilter(
                ExistenceFilter.newBuilder().setTargetId(1).setCount(0)
            ).build())
        }
        snapshot(3)
        withStore { store ->
            assertEquals(2L, store.read()["005930"])
            assertEquals(1L, store.read()["005930"])
            assertTrue(store.read().isEmpty())
            assertEquals(listOf(0L, 1L, 2L, 0L), requested.toList())
        }
    }
}
