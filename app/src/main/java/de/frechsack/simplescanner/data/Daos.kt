package de.frechsack.simplescanner.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentDao {
    @Query(
        """
        SELECT d.id, d.name, d.createdAt, d.updatedAt,
               (SELECT COUNT(*) FROM pages p WHERE p.documentId = d.id) AS pageCount,
               (SELECT p.fileName FROM pages p WHERE p.documentId = d.id ORDER BY p.position LIMIT 1) AS coverFileName
        FROM documents d
        WHERE :query = ''
           OR d.name LIKE '%' || :query || '%'
           OR d.id IN (SELECT documentId FROM pages WHERE ocrText LIKE '%' || :query || '%')
        ORDER BY d.updatedAt DESC
        """,
    )
    fun observeList(query: String): Flow<List<DocumentListItem>>

    @Query("SELECT * FROM documents WHERE id = :id")
    fun observeDocument(id: Long): Flow<DocumentEntity?>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun getDocument(id: Long): DocumentEntity?

    @Insert
    suspend fun insertDocument(doc: DocumentEntity): Long

    @Query("UPDATE documents SET name = :name, updatedAt = :now WHERE id = :id")
    suspend fun rename(id: Long, name: String, now: Long)

    @Query("UPDATE documents SET updatedAt = :now WHERE id = :id")
    suspend fun touch(id: Long, now: Long)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deleteDocument(id: Long)
}

@Dao
interface PageDao {
    @Query("SELECT * FROM pages WHERE documentId = :documentId ORDER BY position")
    fun observePages(documentId: Long): Flow<List<PageEntity>>

    @Query("SELECT * FROM pages WHERE documentId = :documentId ORDER BY position")
    suspend fun getPages(documentId: Long): List<PageEntity>

    @Query("SELECT * FROM pages WHERE id = :id")
    suspend fun getPage(id: Long): PageEntity?

    @Query("SELECT id FROM pages WHERE ocrJson IS NULL")
    suspend fun getPendingOcrIds(): List<Long>

    @Query("SELECT COALESCE(MAX(position), -1) FROM pages WHERE documentId = :documentId")
    suspend fun maxPosition(documentId: Long): Int

    @Insert
    suspend fun insert(page: PageEntity): Long

    @Query("UPDATE pages SET fileName = :fileName, width = :width, height = :height, ocrJson = NULL, ocrText = '' WHERE id = :id")
    suspend fun replaceImage(id: Long, fileName: String, width: Int, height: Int)

    @Query("UPDATE pages SET ocrJson = :json, ocrText = :text WHERE id = :id")
    suspend fun setOcr(id: Long, json: String, text: String)

    @Query("UPDATE pages SET position = :position WHERE id = :id")
    suspend fun setPosition(id: Long, position: Int)

    @Query("DELETE FROM pages WHERE id = :id")
    suspend fun delete(id: Long)

    @Transaction
    suspend fun reorder(orderedIds: List<Long>) {
        orderedIds.forEachIndexed { index, id -> setPosition(id, index) }
    }

    /** Nach dem Löschen die Positionen wieder lückenlos machen. */
    @Transaction
    suspend fun compact(documentId: Long) {
        getPages(documentId).forEachIndexed { index, p -> if (p.position != index) setPosition(p.id, index) }
    }
}
