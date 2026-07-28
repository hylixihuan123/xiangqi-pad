package com.sojourners.xiangqi.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import net.sf.sevenzipjbinding.ExtractOperationResult
import net.sf.sevenzipjbinding.IInArchive
import net.sf.sevenzipjbinding.ISequentialOutStream
import net.sf.sevenzipjbinding.PropID
import net.sf.sevenzipjbinding.SevenZip
import net.sf.sevenzipjbinding.impl.RandomAccessFileInStream
import java.io.RandomAccessFile

/**
 * 从压缩包中解压 APK 文件
 */
fun extractAndInstallApk(context: Context, archiveFile: java.io.File, originalFileName: String): java.io.File? {
    // 如果是直接的 APK 文件，不需要解压
    if (originalFileName.endsWith(".apk")) {
        return archiveFile
    }

    var randomAccessFile: RandomAccessFile? = null
    var inArchive: IInArchive? = null

    try {
        randomAccessFile = RandomAccessFile(archiveFile, "r")
        val inStream = RandomAccessFileInStream(randomAccessFile)
        inArchive = SevenZip.openInArchive(null, inStream)

        val itemCount = inArchive.numberOfItems

        // 查找 .apk 文件
        for (i in 0 until itemCount) {
            val isDir = inArchive.getProperty(i, PropID.IS_FOLDER) as? Boolean ?: false
            if (isDir) continue

            val path = inArchive.getStringProperty(i, PropID.PATH) ?: continue
            val name = java.io.File(path).name

            if (name.endsWith(".apk")) {
                val apkFile = java.io.File(context.cacheDir, "update_${System.currentTimeMillis()}.apk")
                var outStream: java.io.FileOutputStream? = null

                try {
                    val result = inArchive.extractSlow(i, object : ISequentialOutStream {
                        override fun write(data: ByteArray): Int {
                            if (outStream == null) {
                                outStream = java.io.FileOutputStream(apkFile)
                            }
                            outStream!!.write(data)
                            return data.size
                        }
                    })

                    outStream?.close()
                    outStream = null

                    if (result == ExtractOperationResult.OK) {
                        archiveFile.delete() // 删除压缩包
                        return apkFile
                    } else {
                        Log.e("ApkExtract", "解压失败: $name, result=$result")
                        if (apkFile.exists()) apkFile.delete()
                    }
                } catch (e: Exception) {
                    outStream?.close()
                    Log.e("ApkExtract", "解压异常: $name - ${e.message}")
                    if (apkFile.exists()) apkFile.delete()
                } finally {
                    outStream?.close()
                }
            }
        }

        Log.e("ApkExtract", "压缩包中未找到 APK 文件")
        return null

    } catch (e: Exception) {
        Log.e("ApkExtract", "打开压缩包失败: ${e.message}", e)
        return null
    } finally {
        try { inArchive?.close() } catch (_: Exception) {}
        try { randomAccessFile?.close() } catch (_: Exception) {}
    }
}

/**
 * 安装 APK
 */
fun installApk(context: Context, apkFile: java.io.File) {
    try {
        val intent = Intent(Intent.ACTION_VIEW)
        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        } else {
            Uri.fromFile(apkFile)
        }
        intent.setDataAndType(uri, "application/vnd.android.package-archive")
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (e: Exception) {
        Log.e("ApkInstall", "安装失败", e)
    }
}
