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

/** '기록 보내기' 파일 하나만 다른 앱(카톡·메일)에 잠깐 읽게 해 준다. */
class LogProvider : ContentProvider() {
    companion object {
        const val FILE = "autocall-log.txt"
        private const val AUTHORITY = "com.hanul.autocall.log"
        fun uri(context: Context): Uri = Uri.parse("content://$AUTHORITY/$FILE")
    }

    private fun file(): File = File(File(context!!.cacheDir, "share"), FILE)

    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (uri.lastPathSegment != FILE) throw FileNotFoundException()
        return ParcelFileDescriptor.open(file(), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri) = "text/plain"

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val c = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE))
        c.addRow(arrayOf<Any>(FILE, file().length()))
        return c
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
}
