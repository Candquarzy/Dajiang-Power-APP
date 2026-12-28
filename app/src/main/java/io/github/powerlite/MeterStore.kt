package io.github.powerlite

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Only the preview/debug manifests declare this signature-protected receiver. */
class MeterReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reading = parseReading(intent.getStringArrayListExtra("panel") ?: return) ?: return
        val work = goAsync()
        MeterStore.get(context).record(reading) { work.finish() }
    }
}

class MeterStore private constructor(context: Context) : SQLiteOpenHelper(context, "meter.db", null, 1) {
    companion object {
        private var instance: MeterStore? = null
        @Synchronized fun get(context: Context) = instance ?: MeterStore(context.applicationContext).also { instance = it }
    }
    @OptIn(ExperimentalCoroutinesApi::class)
    private val writer = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    val changes = MutableStateFlow(0L)
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE meter(t INTEGER, outflow INTEGER, watts INTEGER, battery INTEGER,
            temp TEXT, remaining TEXT, ac INTEGER, a1 INTEGER, a2 INTEGER, c1 INTEGER, c2 INTEGER,
            s1 INTEGER, s2 INTEGER, PRIMARY KEY(t,outflow))""")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun record(r: Reading, done: () -> Unit = {}) {
        writer.launch {
            try {
                val args = listOf<Any?>(r.second, if (r.output) 1 else 0, r.watts, r.battery,
                    r.temperature, r.remaining, r.ac) + r.usb + r.sdc
                writableDatabase.execSQL("INSERT OR REPLACE INTO meter VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)", args.toTypedArray())
                writableDatabase.execSQL("DELETE FROM meter WHERE t < ?", arrayOf(r.second - 30L * 86400))
                changes.update { it + 1 }
            } finally { done() }
        }
    }

    fun clear() {
        writer.launch {
            writableDatabase.delete("meter", null, null)
            changes.update { it + 1 }
        }
    }

    suspend fun history(): List<Reading> = withContext(Dispatchers.IO) {
        val readings = ArrayList<Reading>()
        readableDatabase.rawQuery("SELECT * FROM meter ORDER BY t DESC LIMIT 43200", null).use { cursor ->
            fun number(i: Int) = if (cursor.isNull(i)) null else cursor.getInt(i)
            while (cursor.moveToNext()) {
                readings.add(Reading(cursor.getLong(0), cursor.getInt(1) == 1, cursor.getInt(2),
                    number(3), cursor.getString(4), cursor.getString(5), number(6),
                    List(4) { number(7 + it) }, List(2) { number(11 + it) }))
            }
        }
        readings.reverse()
        readings
    }
}
