package com.simplified.app.data

import android.content.Context
import android.util.Log
import com.simplified.core.AppData
import com.simplified.core.Category
import com.simplified.core.Codec
import com.simplified.core.DayFocus
import com.simplified.core.Defaults
import com.simplified.core.Holidays
import com.simplified.core.ImportBundle
import com.simplified.core.Item
import com.simplified.core.ItemType
import com.simplified.core.LayerEntry
import com.simplified.core.ListTask
import com.simplified.core.Mask
import com.simplified.core.Masker
import com.simplified.core.Ops
import com.simplified.core.Settings
import com.simplified.core.Speech
import com.simplified.core.SpokenTask
import com.simplified.core.TaskList
import com.simplified.core.Today
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.time.LocalDate

/**
 * Holds everything in memory and keeps an encrypted copy on the phone (AES-256-GCM, key wrapped by
 * the hardware keystore). Every change goes through [update] so the file, the reminders and the
 * phone calendar all follow.
 */
class Store(private val context: Context, private val scope: CoroutineScope) {
    private val dir = File(context.filesDir, "simplified").apply { mkdirs() }
    private val box = SealedBox("data", File(dir, "data.key"))
    private val file = File(dir, "data.sealed")

    private val _data = MutableStateFlow(AppData())
    val data: StateFlow<AppData> = _data
    val loaded = MutableStateFlow(false)
    @Volatile var loadProblem: String? = null
        private set

    /** Fires after every change made in the app (not changes that came in from the phone calendar). */
    val localChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    /** Fires after every change of any kind, for reminders. */
    val anyChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 16)

    private val saveMutex = Mutex()
    private var saveJob: Job? = null

    fun load() {
        scope.launch(Dispatchers.IO) { loadNow() }
    }

    /** For broadcast receivers and jobs that may run before the app's screen opens. */
    fun loadBlocking() = loadNow()

    @Synchronized
    private fun loadNow() {
        if (loaded.value) return
        var d = AppData()
        if (file.exists()) {
            try {
                d = Codec.fromJson(String(box.open(file.readBytes()), Charsets.UTF_8))
            } catch (e: Exception) {
                Log.e("Simplified", "could not open data", e)
                loadProblem = "Your saved calendar could not be opened on this phone. It was kept aside; restore a backup from More → Backup."
                val aside = File(dir, "unreadable-${System.currentTimeMillis()}.sealed")
                file.renameTo(aside)
                box.reset()
            }
        }
        _data.value = Holidays.seed(d)
        loaded.value = true
    }

    fun update(f: (AppData) -> AppData) {
        _data.update(f)
        scheduleSave()
        localChanges.tryEmit(Unit)
        anyChanges.tryEmit(Unit)
    }

    /** Changes that came from the phone calendar: saved, but not pushed back. */
    fun updateFromSync(f: (AppData) -> AppData) {
        _data.update(f)
        scheduleSave()
        anyChanges.tryEmit(Unit)
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch(Dispatchers.IO) {
            delay(250)
            saveNow()
        }
    }

    suspend fun saveNow() = saveMutex.withLock {
        try {
            val bytes = box.seal(Codec.toJson(_data.value).toByteArray(Charsets.UTF_8))
            SealedBox.writeAtomically(file, bytes)
        } catch (e: Exception) {
            Log.e("Simplified", "save failed", e)
        }
    }

    fun flushBlocking() = runBlocking(Dispatchers.IO) { saveNow() }

    // ------------------------------------------------------------------ items

    fun upsertItem(item: Item) {
        val now = System.currentTimeMillis()
        update { d ->
            val exists = d.items.any { it.id == item.id }
            val fixed = item.copy(updatedAt = now, createdAt = if (item.createdAt == 0L) now else item.createdAt)
            d.copy(items = if (exists) d.items.map { if (it.id == item.id) fixed else it } else d.items + fixed)
        }
    }

    /** Removes an item and returns it so the snackbar can bring it back. */
    fun deleteItem(id: String): Item? {
        var removed: Item? = null
        update { d ->
            removed = d.items.firstOrNull { it.id == id }
            val ev = removed?.sync?.eventId
            d.copy(items = d.items.filter { it.id != id }, pendingRowDeletes = if (ev != null) d.pendingRowDeletes + ev else d.pendingRowDeletes)
        }
        return removed
    }

    fun restoreItem(item: Item) {
        update { d ->
            val ev = item.sync.eventId
            d.copy(items = d.items.filter { it.id != item.id } + item, pendingRowDeletes = if (ev != null) d.pendingRowDeletes - ev else d.pendingRowDeletes)
        }
    }

    fun toggleDone(itemId: String, day: LocalDate) = update { d -> Ops.toggleItem(d, itemId, day, System.currentTimeMillis()) }

    /** Sets a task done or not by its key ("i/<id>" or "l/<list>/<task>"), as the widget and the focus card do. */
    fun setDone(key: String, day: LocalDate, done: Boolean) = update { d -> Ops.setDoneByKey(d, key, day, done, System.currentTimeMillis()) }

    fun duplicate(item: Item): Item {
        val copy = item.copy(id = Defaults.newId(), title = item.title, createdAt = 0, sync = com.simplified.core.SyncMeta(), done = false, doneOn = emptySet(),
            milestones = item.milestones.map { it.copy(id = Defaults.newId()) }, source = com.simplified.core.Source.APP)
        upsertItem(copy)
        return copy
    }

    // ------------------------------------------------------------------ lists

    fun upsertList(list: TaskList) = update { d ->
        val l = if (list.createdAt == 0L) list.copy(createdAt = System.currentTimeMillis()) else list
        d.copy(lists = if (d.lists.any { it.id == l.id }) d.lists.map { if (it.id == l.id) l else it } else d.lists + l)
    }

    fun deleteList(id: String): TaskList? {
        var removed: TaskList? = null
        update { d -> removed = d.lists.firstOrNull { it.id == id }; d.copy(lists = d.lists.filter { it.id != id }) }
        return removed
    }

    fun restoreList(l: TaskList) = update { d -> d.copy(lists = d.lists.filter { it.id != l.id } + l) }

    fun upsertTask(listId: String, task: ListTask) = update { d ->
        d.copy(lists = d.lists.map { l ->
            if (l.id != listId) l else {
                val tasks = if (l.tasks.any { it.id == task.id }) l.tasks.map { if (it.id == task.id) task else it } else l.tasks + task
                val sections = if (task.section.isNotEmpty() && task.section !in l.sections) l.sections + task.section else l.sections
                l.copy(tasks = tasks, sections = sections)
            }
        })
    }

    fun deleteTask(listId: String, taskId: String) = update { d ->
        d.copy(lists = d.lists.map { l -> if (l.id != listId) l else l.copy(tasks = l.tasks.filter { it.id != taskId }) })
    }

    fun toggleTask(listId: String, taskId: String) = update { d -> Ops.toggleTask(d, listId, taskId, System.currentTimeMillis()) }

    // ------------------------------------------------------------------ layers, categories, masks, settings

    fun upsertLayer(layer: LayerEntry) = update { d ->
        d.copy(layers = if (d.layers.any { it.id == layer.id }) d.layers.map { if (it.id == layer.id) layer else it } else d.layers + layer)
    }

    fun deleteLayer(id: String) = update { d -> d.copy(layers = d.layers.filter { it.id != id }) }

    fun upsertCategory(c: Category) = update { d ->
        d.copy(categories = if (d.categories.any { it.id == c.id }) d.categories.map { if (it.id == c.id) c else it } else d.categories + c)
    }

    /** Deletes a category; its items and lists move to [moveTo]. */
    fun deleteCategory(id: String, moveTo: String) = update { d ->
        d.copy(
            categories = d.categories.filter { it.id != id },
            items = d.items.map { if (it.category == id) it.copy(category = moveTo, updatedAt = System.currentTimeMillis()) else it },
            lists = d.lists.map { if (it.category == id) it.copy(category = moveTo) else it },
            settings = d.settings.copy(defaultCategory = if (d.settings.defaultCategory == id) moveTo else d.settings.defaultCategory,
                hiddenCategories = d.settings.hiddenCategories - id),
        )
    }

    fun moveCategory(id: String, delta: Int) = update { d ->
        val i = d.categories.indexOfFirst { it.id == id }
        val j = (i + delta).coerceIn(0, d.categories.size - 1)
        if (i < 0 || i == j) d else d.copy(categories = d.categories.toMutableList().apply { add(j, removeAt(i)) })
    }

    fun addMask(real: String) = update { d ->
        if (real.isBlank() || d.masks.any { it.real.equals(real.trim(), true) }) d
        else d.copy(masks = d.masks + Mask(real.trim(), Masker.nextCode(d.masks)))
    }

    fun removeMask(real: String) = update { d -> d.copy(masks = d.masks.filter { it.real != real }) }

    fun settings(f: (Settings) -> Settings) = update { d -> d.copy(settings = f(d.settings)) }

    // ------------------------------------------------------------------ Today

    /** Names a day ("Home day", "Pune trip"). A blank name goes back to the automatic one. */
    fun setDayName(day: LocalDate, name: String?) = update { d -> Today.withDayName(d, day, name) }

    /** Moves every unfinished earlier task to [today] and returns what it was, for undo. */
    fun moveCarriedToToday(today: LocalDate): AppData {
        val before = _data.value
        update { d -> Today.moveCarriedToToday(d, today, System.currentTimeMillis()) }
        return before
    }

    /** Puts items and lists back the way they were (undo for "Move all to today"). */
    fun restoreItemsAndLists(before: AppData) = update { d -> d.copy(items = before.items, lists = before.lists) }

    /** Sets or (with null) clears a day's focus. */
    fun setFocus(day: LocalDate, focus: DayFocus?) = update { d -> Today.withFocus(d, day, focus) }

    fun setFocusDone(day: LocalDate, done: Boolean) = update { d -> Today.setFocusDone(d, day, done, System.currentTimeMillis()) }

    /** Turns a focus in your own words into a high-priority task on that day, linked to the focus. */
    fun focusAsTask(day: LocalDate): Item? {
        val f = _data.value.focus[day] ?: return null
        val now = System.currentTimeMillis()
        val task = newItem(day, ItemType.TASK).copy(title = f.text, priority = com.simplified.core.Priority.HIGH, createdAt = now, updatedAt = now)
        update { d -> Today.focusAsTask(d, day, task) }
        return task
    }

    // ------------------------------------------------------------------ bulk

    /** Adds the spoken tasks that got a yes, in one step. Returns a way to take them all back. */
    fun addSpoken(tasks: List<SpokenTask>): () -> Unit {
        val now = System.currentTimeMillis()
        val s = _data.value.settings
        val (toLists, toDays) = tasks.partition { t -> t.listId?.let { _data.value.list(it) } != null }
        val items = toDays.map { Speech.toItem(it, Defaults.newId(), s).copy(createdAt = now, updatedAt = now) }
        val entries = toLists.map { it.listId.orEmpty() to Speech.toListTask(it, Defaults.newId()) }
        update { d ->
            d.copy(items = d.items + items, lists = d.lists.map { l -> l.copy(tasks = l.tasks + entries.filter { it.first == l.id }.map { it.second }) })
        }
        return {
            items.forEach { deleteItem(it.id) }
            entries.forEach { (list, task) -> deleteTask(list, task.id) }
        }
    }

    /** Adds what a code brought, leaving out the items in [skipped] (already in the calendar). */
    fun importBundle(b: ImportBundle, skipped: Set<String> = emptySet()) {
        val now = System.currentTimeMillis()
        val kept = b.items.filter { it.id !in skipped }
        update { d ->
            d.copy(
                items = d.items + kept.map { it.copy(createdAt = now, updatedAt = now) },
                lists = d.lists + b.lists,
                layers = d.layers + b.layers,
                focus = d.focus + com.simplified.core.ImportCode.resolveFocus(b, kept.map { it.id }.toSet(), d),
                // chapters with a name you already have are replaced, so pasting a code twice doesn't double them
                life = b.life?.let { n -> d.life.copy(birth = n.birth ?: d.life.birth, chapters = (d.life.chapters.filter { c -> n.chapters.none { it.name.equals(c.name, true) } } + n.chapters).sortedBy { it.start }) } ?: d.life,
            )
        }
    }

    /** Replaces everything (restore from backup). Phone calendar ids are dropped so rows are rebuilt cleanly. */
    fun replaceAll(newData: AppData) = update { d ->
        Holidays.seed(newData.copy(
            items = newData.items.map { it.copy(sync = com.simplified.core.SyncMeta()) },
            pendingRowDeletes = d.items.mapNotNull { it.sync.eventId }.toSet() + d.pendingRowDeletes,
            settings = newData.settings.copy(phoneLink = d.settings.phoneLink, onboarded = true),
            sync = d.sync,
        ))
    }

    fun deleteEverything() = update { d ->
        Holidays.seed(AppData(
            settings = Settings(onboarded = true, phoneLink = d.settings.phoneLink),
            pendingRowDeletes = d.items.mapNotNull { it.sync.eventId }.toSet() + d.pendingRowDeletes,
            sync = d.sync,
        ))
    }

    fun newItem(date: LocalDate, type: ItemType = ItemType.EVENT): Item {
        val s = _data.value.settings
        return Item(id = Defaults.newId(), title = "", date = date, type = type, category = s.defaultCategory, reminders = s.defaultReminders)
    }
}
