package com.simplified.core

import java.time.LocalDate

/**
 * Ticking things off, in one place so the app, the home-screen widget and reminder buttons all
 * behave the same. One-off tasks remember when they were ticked (for the Friday review).
 */
object Ops {
    /** Marks an item done or not on [day]. Repeating tasks keep one done date per day. */
    fun setItemDone(data: AppData, id: String, day: LocalDate, done: Boolean, now: Long): AppData =
        data.copy(items = data.items.map { it ->
            when {
                it.id != id -> it
                it.repeat.isRepeating ->
                    if ((day in it.doneOn) == done) it
                    else it.copy(doneOn = if (done) it.doneOn + day else it.doneOn - day, updatedAt = now)
                it.done == done -> it
                else -> it.copy(done = done, doneAt = if (done) now else 0, updatedAt = now)
            }
        })

    fun toggleItem(data: AppData, id: String, day: LocalDate, now: Long): AppData {
        val item = data.item(id) ?: return data
        return setItemDone(data, id, day, !item.isDoneOn(day), now)
    }

    fun setTaskDone(data: AppData, listId: String, taskId: String, done: Boolean, now: Long): AppData =
        data.copy(lists = data.lists.map { l ->
            if (l.id != listId) l
            else l.copy(tasks = l.tasks.map { t -> if (t.id != taskId || t.done == done) t else t.copy(done = done, doneAt = if (done) now else 0) })
        })

    fun toggleTask(data: AppData, listId: String, taskId: String, now: Long): AppData {
        val t = data.list(listId)?.tasks?.firstOrNull { it.id == taskId } ?: return data
        return setTaskDone(data, listId, taskId, !t.done, now)
    }

    /** Splits a task key: "i/<item id>" gives (id, null); "l/<list id>/<task id>" gives (list id, task id). */
    fun parseKey(key: String): Pair<String, String?>? = when {
        key.startsWith("i/") -> key.removePrefix("i/").takeIf { it.isNotEmpty() }?.let { it to null }
        key.startsWith("l/") -> {
            val rest = key.removePrefix("l/")
            val slash = rest.indexOf('/')
            if (slash <= 0 || slash == rest.length - 1) null else rest.substring(0, slash) to rest.substring(slash + 1)
        }
        else -> null
    }

    /** Ticks a task by its key, as Today, the focus card and the widget name them. */
    fun setDoneByKey(data: AppData, key: String, day: LocalDate, done: Boolean, now: Long): AppData {
        val (a, b) = parseKey(key) ?: return data
        return if (b == null) setItemDone(data, a, day, done, now) else setTaskDone(data, a, b, done, now)
    }
}
