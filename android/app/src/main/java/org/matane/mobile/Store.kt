package org.matane.mobile

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import com.google.gson.Gson
import kotlinx.coroutines.flow.*

@Entity(tableName="books")
data class BookRow(@PrimaryKey val id:String, val record:String, val details:String?=null, val reader:String?=null)
@Entity(tableName="jobs",primaryKeys=["bookId","url"])
data class JobRow(val bookId:String,val url:String,val record:String,val generation:String)
@Entity(tableName="categories")
data class CategoryRow(@PrimaryKey val name:String)
@Entity(tableName="queries")
data class QueryRow(@PrimaryKey val term:String,val stamp:Long)

@Dao
interface ShelfDao {
    @Query("SELECT * FROM books") fun observe():Flow<List<BookRow>>
    @Query("SELECT * FROM books WHERE id=:id") suspend fun get(id:String):BookRow?
    @Query("UPDATE books SET reader=NULL WHERE id=:id") suspend fun resetReader(id:String)
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun put(value:BookRow)
    @Query("SELECT * FROM jobs ORDER BY rowid DESC") fun jobs():Flow<List<JobRow>>
    @Query("SELECT * FROM jobs WHERE bookId=:id AND url=:url") suspend fun job(id:String,url:String):JobRow?
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun putJob(row:JobRow)
    @Query("DELETE FROM jobs WHERE bookId=:id AND url=:url") suspend fun remove(id:String,url:String)
    @Query("SELECT name FROM categories ORDER BY rowid") fun categories():Flow<List<String>>
    @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun add(row:CategoryRow)
    @Query("DELETE FROM categories WHERE name=:name") suspend fun delete(name:String)
    @Query("SELECT term FROM queries ORDER BY stamp DESC LIMIT 20") fun queries():Flow<List<String>>
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun addQuery(row:QueryRow)
    @Query("DELETE FROM queries WHERE term NOT IN (SELECT term FROM queries ORDER BY stamp DESC LIMIT 20)") suspend fun pruneQueries()
    @Query("DELETE FROM queries") suspend fun clearQueries()
}
@Database(entities=[BookRow::class,JobRow::class,CategoryRow::class,QueryRow::class],version=1,exportSchema=false)
abstract class ShelfDb:RoomDatabase(){ abstract fun shelf():ShelfDao }
private val Context.preferences by preferencesDataStore("preferences")
val json = Gson()
internal inline fun <reified T> String.decode():T = json.fromJson(this,T::class.java)

class MobileStore(private val context:Context) {
    val db = Room.databaseBuilder(context,ShelfDb::class.java,"library.db").build()
    val dao = db.shelf()
    private val settingsKey = stringPreferencesKey("prefs-v1")
    val preferences = context.preferences.data.map { values ->
        val raw = values[settingsKey]
        val stored = raw?.decode<Preferences>() ?: Preferences()
        val prefs = stored.copy(adult=true,selectedRoutes=if(stored.selectedRoutes[JM_ID]?.startsWith("comic18j-")==true)stored.selectedRoutes-JM_ID else stored.selectedRoutes,
            jmManual=stored.jmManual && stored.selectedRoutes[JM_ID]?.startsWith("comic18j-")!=true)
        // Only migrate the old global single-page default. The per-book rows are independent.
        if (raw != null && prefs.reader.mode == ReadingMode.SINGLE &&
            !com.google.gson.JsonParser.parseString(raw).asJsonObject.has("pinnedSources"))
            prefs.copy(reader=prefs.reader.copy(mode=ReadingMode.AUTO))
        else prefs
    }
    suspend fun configure(p:Preferences) = context.preferences.edit { it[settingsKey]=json.toJson(p) }
    val entries = dao.observe().map { rows -> rows.map { it.record.decode<ShelfEntry>() } }
    val downloads = dao.jobs().map { rows -> rows.map { it.record.decode<Download>() } }
    suspend fun details(id:String):Details? = dao.get(id)?.details?.decode()
    suspend fun prefs(id:String):ReaderPrefs? = dao.get(id)?.reader?.decode()
    suspend fun change(book:Book, detail:Details?=null, prefs:ReaderPrefs?=null, apply:(ShelfEntry)->ShelfEntry={it}) {
        db.withTransaction {
            val old=dao.get(book.id)
            val entry=old?.record?.decode<ShelfEntry>() ?: ShelfEntry(book)
            val result=apply(if(detail!=null) entry.copy(book=detail.book) else entry)
            dao.put(BookRow(book.id,json.toJson(result),detail?.let(json::toJson) ?: old?.details,prefs?.let(json::toJson) ?: old?.reader))
        }
    }
}
