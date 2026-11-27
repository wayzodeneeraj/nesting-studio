package com.geoproof.pro.ui.gallery

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.geoproof.pro.AppContainer
import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.data.db.MediaType
import com.geoproof.pro.data.db.ProjectEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class GalleryCategory(val label: String) {
    ALL("All files"), PHOTOS("Photos"), GPS("GPS photos"), FRAMED("Framed"), SCANS("Scans"), PDFS("PDFs"), TEXT("Text"), FAVOURITES("Favourites");

    fun matches(m: MediaEntity): Boolean = when (this) {
        ALL -> true
        PHOTOS -> m.type == MediaType.PHOTO
        GPS -> m.type == MediaType.GPS_PHOTO || (m.mimeType.startsWith("image/") && m.latitude != null)
        FRAMED -> m.type == MediaType.FRAMED_PHOTO
        SCANS -> m.type == MediaType.SCAN
        PDFS -> m.type == MediaType.PDF
        TEXT -> m.type == MediaType.TEXT
        FAVOURITES -> m.favorite
    }
}

enum class SortBy(val label: String) { NEWEST("Newest first"), OLDEST("Oldest first"), NAME("Name"), SIZE("Largest first") }

data class GalleryFilter(val category: GalleryCategory = GalleryCategory.ALL, val query: String = "", val sort: SortBy = SortBy.NEWEST, val projectId: Long? = null)

fun applyFilter(all: List<MediaEntity>, f: GalleryFilter, projects: Map<Long, ProjectEntity>): List<MediaEntity> {
    val q = f.query.trim().lowercase()
    return all.asSequence()
        .filter { f.category.matches(it) }
        .filter { f.projectId == null || it.projectId == f.projectId }
        .filter {
            q.isEmpty() || listOfNotNull(it.displayName, it.address, it.remarks, it.ocrText, it.referenceNo, it.projectId?.let { p -> projects[p]?.name }, it.type.label)
                .any { s -> s.lowercase().contains(q) }
        }
        .let { s ->
            when (f.sort) {
                SortBy.NEWEST -> s.sortedByDescending { it.createdAt }
                SortBy.OLDEST -> s.sortedBy { it.createdAt }
                SortBy.NAME -> s.sortedBy { it.displayName.lowercase() }
                SortBy.SIZE -> s.sortedByDescending { it.sizeBytes }
            }
        }.toList()
}

class GalleryViewModel(val c: AppContainer, initialCategory: GalleryCategory, initialProject: Long?) : ViewModel() {
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val projects = c.db.projects().observeAll().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val filter = MutableStateFlow(GalleryFilter(category = initialCategory, projectId = initialProject))
    val selection = MutableStateFlow<Set<Long>>(emptySet())
    val message = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow<String?>(null)
    val items: StateFlow<List<MediaEntity>> = combine(c.db.media().observeActive(), filter, projects) { all, f, ps -> applyFilter(all, f, ps.associateBy { it.id }) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun setCategory(cat: GalleryCategory) { filter.value = filter.value.copy(category = cat) }
    fun setQuery(q: String) { filter.value = filter.value.copy(query = q) }
    fun setSort(s: SortBy) { filter.value = filter.value.copy(sort = s) }
    fun setProject(id: Long?) { filter.value = filter.value.copy(projectId = id) }
    fun toggleGrid() = viewModelScope.launch { c.settings.update { it.copy(galleryGrid = !it.galleryGrid) } }

    fun toggle(id: Long) { selection.value = if (id in selection.value) selection.value - id else selection.value + id }
    fun selectAll() { selection.value = items.value.map { it.id }.toSet() }
    fun clearSelection() { selection.value = emptySet() }
    private fun selected() = items.value.filter { it.id in selection.value }

    fun delete(ids: Collection<Long>) = viewModelScope.launch { c.library.moveToBin(ids.toList()); message.value = "${ids.size} item(s) moved to the recycle bin"; clearSelection() }
    fun move(ids: Collection<Long>, projectId: Long?) = viewModelScope.launch { c.db.media().assignProject(ids.toList(), projectId); message.value = "Moved ${ids.size} item(s)"; clearSelection() }
    fun favorite(m: MediaEntity) = viewModelScope.launch { c.db.media().setFavorite(m.id, !m.favorite) }

    fun shareIntent(ids: Collection<Long>, stripLocation: Boolean, stripAll: Boolean): Intent? {
        val list = items.value.filter { it.id in ids }
        return if (list.isEmpty()) null else c.library.shareIntent(list, stripLocation, stripAll)
    }

    fun exportToDevice(ids: Collection<Long>, stripLocation: Boolean) = viewModelScope.launch {
        busy.value = "Saving to device…"
        var n = 0
        items.value.filter { it.id in ids }.forEach { m -> c.library.exportToDeviceGallery(m, stripLocation)?.let { u -> n++; c.db.media().update(m.copy(galleryUri = u.toString())) } }
        busy.value = null
        message.value = "Saved $n item(s) to device storage"; clearSelection()
    }

    fun mergePdfs(ids: Collection<Long>, name: String) = viewModelScope.launch {
        val pdfs = items.value.filter { it.id in ids && it.type == MediaType.PDF }.sortedBy { it.createdAt }
        if (pdfs.size < 2) { message.value = "Select at least two PDFs"; return@launch }
        busy.value = "Merging PDFs…"
        runCatching {
            val f = c.library.newFile(c.library.mediaDir, "pdf")
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { c.pdfTools.merge(pdfs.map { c.library.file(it.fileName) }, f) }
            val now = System.currentTimeMillis()
            c.library.register(MediaEntity(type = MediaType.PDF, displayName = name, fileName = c.library.rel(f), mimeType = "application/pdf", sizeBytes = f.length(),
                pageCount = runCatching { c.pdfTools.pageCount(f) }.getOrDefault(0), createdAt = now, modifiedAt = now, projectId = pdfs.first().projectId,
                ocrText = pdfs.mapNotNull { it.ocrText }.joinToString("\n\n").ifBlank { null }, source = "PDF tools"))
        }.onSuccess { message.value = "Merged into \"${it.displayName}\"" }.onFailure { message.value = "Merge failed: ${it.message}" }
        busy.value = null; clearSelection()
    }

    fun importImages(uris: List<Uri>) = viewModelScope.launch {
        busy.value = "Importing…"
        val n = uris.count { runCatching { c.library.importImage(it, filter.value.projectId) }.isSuccess }
        busy.value = null
        message.value = "Imported $n photo(s)"
    }

    fun selectedItems() = selected()
}
