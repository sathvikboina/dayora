package com.sonder.app.data.repository

import android.content.Context
import android.net.Uri
import com.sonder.app.data.local.entity.ChapterEntity
import com.sonder.app.data.local.entity.DayMoodEntity
import com.sonder.app.data.local.entity.MomentEntity
import com.sonder.app.data.local.entity.MomentPhotoEntity
import com.sonder.app.data.local.entity.MomentTagEntity
import com.sonder.app.data.local.entity.OpenWhenEnvelopeEntity
import com.sonder.app.util.BackupManager
import com.sonder.app.util.PhotoVaultManager
import java.io.InputStream
import java.io.OutputStream

/**
 * Repository abstracting encrypted backup/restore, CSV export, and encrypted photo vault operations.
 */
interface VaultRepository {
    fun exportCsv(
        outputStream: OutputStream,
        moments: List<MomentEntity>,
        tags: List<MomentTagEntity>
    )

    fun exportEncrypted(
        outputStream: OutputStream,
        password: String,
        moments: List<MomentEntity>,
        tags: List<MomentTagEntity>,
        photos: List<MomentPhotoEntity>,
        chapters: List<ChapterEntity>,
        envelopes: List<OpenWhenEnvelopeEntity>,
        dayMoods: List<DayMoodEntity>
    )

    fun restoreEncrypted(
        inputStream: InputStream,
        password: String
    ): BackupManager.RestoredVault

    fun savePhotoFromUri(uri: Uri): String?
    fun deletePhoto(fileName: String)
    fun clearAllPhotos()
}

class DefaultVaultRepository(private val context: Context) : VaultRepository {
    override fun exportCsv(
        outputStream: OutputStream,
        moments: List<MomentEntity>,
        tags: List<MomentTagEntity>
    ) {
        BackupManager.exportCsv(outputStream, moments, tags)
    }

    override fun exportEncrypted(
        outputStream: OutputStream,
        password: String,
        moments: List<MomentEntity>,
        tags: List<MomentTagEntity>,
        photos: List<MomentPhotoEntity>,
        chapters: List<ChapterEntity>,
        envelopes: List<OpenWhenEnvelopeEntity>,
        dayMoods: List<DayMoodEntity>
    ) {
        BackupManager.exportEncrypted(
            context = context,
            output = outputStream,
            password = password,
            moments = moments,
            tags = tags,
            photos = photos,
            chapters = chapters,
            envelopes = envelopes,
            dayMoods = dayMoods
        )
    }

    override fun restoreEncrypted(
        inputStream: InputStream,
        password: String
    ): BackupManager.RestoredVault {
        return BackupManager.restoreEncrypted(context, inputStream, password)
    }

    override fun savePhotoFromUri(uri: Uri): String? =
        PhotoVaultManager.importPhoto(context, uri)

    override fun deletePhoto(fileName: String) {
        PhotoVaultManager.deletePhoto(context, fileName)
    }

    override fun clearAllPhotos() {
        PhotoVaultManager.clearAll(context)
    }
}
