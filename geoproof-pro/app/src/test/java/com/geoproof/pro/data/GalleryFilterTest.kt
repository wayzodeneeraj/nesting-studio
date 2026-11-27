package com.geoproof.pro.data

import com.geoproof.pro.data.db.MediaEntity
import com.geoproof.pro.data.db.MediaType
import com.geoproof.pro.data.db.ProjectEntity
import com.geoproof.pro.ui.gallery.GalleryCategory
import com.geoproof.pro.ui.gallery.GalleryFilter
import com.geoproof.pro.ui.gallery.SortBy
import com.geoproof.pro.ui.gallery.applyFilter
import org.junit.Assert.assertEquals
import org.junit.Test

class GalleryFilterTest {
    private fun m(id: Long, type: MediaType, name: String, t: Long, size: Long = 10, lat: Double? = null, fav: Boolean = false, project: Long? = null, ocr: String? = null, addr: String? = null) =
        MediaEntity(id = id, type = type, displayName = name, fileName = "f$id", mimeType = if (type == MediaType.PDF) "application/pdf" else "image/jpeg",
            sizeBytes = size, createdAt = t, modifiedAt = t, latitude = lat, favorite = fav, projectId = project, ocrText = ocr, address = addr)

    private val items = listOf(
        m(1, MediaType.PHOTO, "Beta", 100, size = 50),
        m(2, MediaType.GPS_PHOTO, "Alpha", 300, lat = 18.5, addr = "Shivaji Nagar, Pune", project = 7),
        m(3, MediaType.PDF, "Invoice", 200, size = 500, ocr = "Total amount 4500 INR"),
        m(4, MediaType.FRAMED_PHOTO, "Gamma", 50, fav = true, project = 7),
        m(5, MediaType.SCAN, "Receipt", 400),
    )
    private val projects = mapOf(7L to ProjectEntity(id = 7, name = "Bridge Repair", createdAt = 0, updatedAt = 0))

    private fun ids(f: GalleryFilter) = applyFilter(items, f, projects).map { it.id }

    @Test fun categories() {
        assertEquals(listOf(2L), ids(GalleryFilter(GalleryCategory.GPS)))
        assertEquals(listOf(3L), ids(GalleryFilter(GalleryCategory.PDFS)))
        assertEquals(listOf(4L), ids(GalleryFilter(GalleryCategory.FAVOURITES)))
        assertEquals(listOf(5L), ids(GalleryFilter(GalleryCategory.SCANS)))
        assertEquals(5, ids(GalleryFilter()).size)
    }

    @Test fun searchCoversOcrAddressAndProjectName() {
        assertEquals(listOf(3L), ids(GalleryFilter(query = "4500")))
        assertEquals(listOf(2L), ids(GalleryFilter(query = "pune")))
        assertEquals(listOf(2L, 4L), ids(GalleryFilter(query = "bridge")))
    }

    @Test fun sortingAndProjectFilter() {
        assertEquals(listOf(5L, 2L, 3L, 1L, 4L), ids(GalleryFilter(sort = SortBy.NEWEST)))
        assertEquals(listOf(4L, 1L, 3L, 2L, 5L), ids(GalleryFilter(sort = SortBy.OLDEST)))
        assertEquals(listOf(2L, 1L, 4L, 3L, 5L), ids(GalleryFilter(sort = SortBy.NAME)))
        assertEquals(3L, ids(GalleryFilter(sort = SortBy.SIZE)).first())
        assertEquals(listOf(2L, 4L), ids(GalleryFilter(projectId = 7)))
    }
}
