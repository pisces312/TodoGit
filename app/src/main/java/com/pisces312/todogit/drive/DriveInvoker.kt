package com.pisces312.todogit.drive

import android.net.Uri

/** Local stand-in for the Google Drive file metadata this app used to consume. */
data class DriveFile(
    val id: String? = null,
    val name: String? = null,
    val modifiedTime: Long? = null,
    val trashed: Boolean = false,
)

/** Google Drive backup is disabled in TodoGit. */
class DriveInvoker {
    suspend fun getFile(folderId: String?): DriveFile? = null

    suspend fun delete(file: DriveFile) = Unit

    suspend fun getFilesByPrefix(folderId: String?, vararg prefix: String?): List<DriveFile> = emptyList()

    suspend fun createFolder(name: String?): DriveFile? = null

    suspend fun createFile(folderId: String, uri: Uri?): DriveFile? = null
}
