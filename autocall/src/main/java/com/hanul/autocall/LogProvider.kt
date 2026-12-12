package com.hanul.autocall

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/** '기록 보내기'·'설정 공유하기' 파일만 다른 앱(카톡·메일)에 잠깐 읽게 해 준다. */
class LogProvider : ContentProvider() {
    companion object {
        const val FILE = "barocall-log.txt"
        const val SETTINGS_FILE = "barocall-settings.txt"
        /** 기록 + 놓친 순간 화면 사진 묶음. */
        const val ZIP_FILE = "barocall-log.zip"
        private const val AUTHORITY = "com.hanul.autocall.log"
        fun uri(context: Context): Uri = Uri.parse("content://$AUTHORITY/$FILE")
        fun zipUri(context: Context): Uri = Uri.parse("content://$AUTHORITY/$ZIP_FILE")
        fun settingsUri(context: Context): Uri = Uri.parse("content://$AUTHORITY/$SETTINGS_FILE")
    }

    private fun file(name: String = FILE): File = File(File(context!!.cacheDir, "share"), name)

    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val name = uri.lastPathSegment
        if (name != FILE && name != SETTINGS_FILE && name != ZIP_FILE) throw FileNotFoundException()
        return ParcelFileDescriptor.open(file(name), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri) = when (uri.lastPathSegment) {
        SETTINGS_FILE -> "application/octet-stream"
        ZIP_FILE -> "application/zip"
        else -> "text/plain"
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val c = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
        val name = when (uri.lastPathSegment) { SETTINGS_FILE -> SETTINGS_FILE; ZIP_FILE -> ZIP_FILE; else -> FILE }
        c.addRow(arrayOf<Any>(name, file(name).length()))
        return c
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}
