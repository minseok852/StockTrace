package com.example.stocktrace.backend.rankings

import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import java.time.Duration
import java.time.Instant

internal data class ViewerSnapshot(val asOf: Instant, val counts: Map<String, Long>)

internal class ViewerCounts(private val path: Path) {
    private val window = Duration.ofDays(7)
    private val database by lazy {
        Files.createDirectories(path.toAbsolutePath().parent)
        val url = "jdbc:sqlite:" + path.toAbsolutePath()
        DriverManager.getConnection(url).use { db ->
            db.createStatement().use {
                it.execute("CREATE TABLE IF NOT EXISTS stock_views(stock TEXT NOT NULL, uid TEXT NOT NULL, seen INTEGER NOT NULL, PRIMARY KEY(stock,uid))")
                it.execute("CREATE INDEX IF NOT EXISTS stock_views_seen ON stock_views(seen)")
            }
        }
        url
    }

    private data class Snapshot(val from: Long, val until: Long, val counts: Map<String, Long>)
    private var snapshot: Snapshot? = null

    @Synchronized fun record(stock: String, uid: String, seen: Instant) {
        DriverManager.getConnection(database).use { db ->
            db.prepareStatement("""INSERT INTO stock_views VALUES (?,?,?) ON CONFLICT(stock,uid)
                DO UPDATE SET seen=MAX(stock_views.seen,excluded.seen)""").use {
                it.setString(1, stock)
                it.setString(2, uid)
                it.setLong(3, seen.toEpochMilli())
                it.executeUpdate()
                snapshot = null
            }
        }
    }

    @Synchronized fun current(): ViewerSnapshot {
        val now = Instant.ofEpochMilli(System.currentTimeMillis())
        return ViewerSnapshot(now, counts(now))
    }

    @Synchronized fun counts(asOf: Instant): Map<String, Long> {
        val now = asOf.toEpochMilli()
        snapshot?.let { if (now >= it.from && now < it.until) return it.counts }
        return DriverManager.getConnection(database).use { db ->
            var until = Long.MAX_VALUE
            // Include future rows in the scan so a clock correction cannot hide their next transition.
            val counts = buildMap<String, Long> {
                db.prepareStatement("SELECT stock, seen FROM stock_views WHERE seen > ?").use {
                    it.setLong(1, asOf.minus(window).toEpochMilli())
                    it.executeQuery().use { rows ->
                        while (rows.next()) {
                            val stock = rows.getString(1)
                            val seen = rows.getLong(2)
                            if (seen <= now) {
                                put(stock, getOrDefault(stock, 0L) + 1)
                                until = minOf(until, seen + window.toMillis())
                            } else until = minOf(until, seen)
                        }
                    }
                }
            }
            snapshot = Snapshot(now, until, counts)
            counts
        }
    }
}
