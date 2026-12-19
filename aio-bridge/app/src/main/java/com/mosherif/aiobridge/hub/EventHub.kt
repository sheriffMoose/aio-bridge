package com.mosherif.aiobridge.hub

import com.mosherif.aiobridge.sdk.Rpc
import org.json.JSONArray
import org.json.JSONObject

/**
 * Module events for plugins to long-poll (`hub.events`). Every event gets the next sequence number; a plugin passes
 * the last cursor it saw and gets everything newer. Keeps the last [PER_TOPIC] events per topic for [KEEP_MS].
 */
class EventHub(private val clock: () -> Long = System::currentTimeMillis) {
    private class Event(val seq: Long, val at: Long, val topic: String, val params: JSONObject)

    private val lock = Object()
    private val events = ArrayDeque<Event>()
    private var seq = 0L
    private val waiting = HashMap<String, Int>() // module id -> polls waiting on its topics

    /** Told which modules a poll waits on, so a module app can be bound before its events are due. */
    @Volatile var onWait: ((moduleId: String) -> Unit)? = null

    fun publish(topic: String, params: JSONObject) =
        synchronized(lock) {
            events += Event(++seq, clock(), topic, params)
            val sameTopic = events.filter { it.topic == topic }
            if (sameTopic.size > PER_TOPIC) events.remove(sameTopic.first())
            lock.notifyAll()
        }

    /** The sink a module's events go to, under its own id. */
    fun sinkFor(moduleId: String): (String, JSONObject) -> Unit = { event, params -> publish("$moduleId.$event", params) }

    /** Events on [topics] after [after], waiting up to [waitMs] for one; returns the new cursor too. */
    fun poll(topics: Set<String>, after: Long, waitMs: Long): Pair<Long, List<JSONObject>> {
        val modules = topics.map { it.substringBefore('.') }.toSet()
        onWait?.let { wake -> modules.forEach { runCatching { wake(it) } } }
        synchronized(lock) {
            modules.forEach { waiting[it] = (waiting[it] ?: 0) + 1 }
            try {
                val from = if (after > seq) 0 else after // a cursor from before a hub restart: send everything kept
                val until = System.nanoTime() + waitMs * 1_000_000 // real time: [clock] only ages events
                while (true) {
                    val cutoff = clock() - KEEP_MS
                    while (events.isNotEmpty() && events.first().at < cutoff) events.removeFirst()
                    val found = events.filter { it.seq > from && it.topic in topics }
                    val left = (until - System.nanoTime()) / 1_000_000
                    if (found.isNotEmpty() || left <= 0) {
                        return seq to found.map { JSONObject().put("method", it.topic).put("params", it.params) }
                    }
                    lock.wait(left)
                }
            } finally {
                modules.forEach { m -> waiting[m] = (waiting[m] ?: 1) - 1 }
            }
        }
    }

    /** True while a plugin is long-polling one of [moduleId]'s topics (keeps that module bound). */
    fun waitingFor(moduleId: String) = synchronized(lock) { (waiting[moduleId] ?: 0) > 0 }

    /** `hub.events {topics: [string], after?: integer}`: only topics of modules the caller's token grants. */
    fun builtin(waitMs: Long = WAIT_MS) =
        RpcHandler.Builtin(timeoutMs = waitMs + 5_000) { params, caller ->
            val list = params.opt("topics") as? JSONArray ?: throw HubError(Rpc.INVALID_PARAMS, "params.topics must be an array")
            val topics =
                (0 until list.length())
                    .map { list.opt(it) as? String ?: throw HubError(Rpc.INVALID_PARAMS, "params.topics[$it] must be a string") }
                    .filter { it.substringBefore('.') in caller.grant.orEmpty() }
                    .toSet()
            val (cursor, found) = poll(topics, params.optLong("after", 0), waitMs)
            JSONObject().put("cursor", cursor).put("events", JSONArray(found))
        }

    companion object {
        const val PER_TOPIC = 100
        const val KEEP_MS = 60_000L
        const val WAIT_MS = 25_000L
    }
}
