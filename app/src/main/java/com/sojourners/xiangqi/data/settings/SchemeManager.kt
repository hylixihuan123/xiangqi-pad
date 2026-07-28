package com.sojourners.xiangqi.data.settings

import android.content.Context
import android.util.Log
import com.sojourners.xiangqi.ui.theme.UiScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * UI方案共享管理器
 */
class SchemeManager(private val context: Context) {

    private val serverUrl = "https://your-server.com:8005"
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    // 本地下载方案存储目录
    private val schemeDir = File(context.filesDir, "downloaded_schemes")

    // ─── API调用 ───

    /**
     * 获取方案列表
     */
    suspend fun getSchemeList(page: Int = 1, size: Int = 20, sort: String = "rating"): Result<SchemeListResult> = withContext(Dispatchers.IO) {
        try {
            val url = "$serverUrl/api/schemes/list?page=$page&size=$size&sort=$sort"
            val request = Request.Builder().url(url).get().build()
            val response = client.newCall(request).execute()
            val json = JSONObject(response.body?.string() ?: "")

            if (json.optString("status") == "ok") {
                val schemes = mutableListOf<SharedScheme>()
                val array = json.optJSONArray("schemes") ?: org.json.JSONArray()
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    schemes.add(SharedScheme(
                        id = item.getInt("id"),
                        name = item.getString("name"),
                        authorName = item.optString("author_name", ""),
                        description = item.optString("description", ""),
                        hasCustomBoard = item.optBoolean("has_custom_board", false),
                        hasCustomPieces = item.optBoolean("has_custom_pieces", false),
                        downloads = item.getInt("downloads"),
                        ratingAvg = item.optDouble("rating_avg", 0.0).toFloat(),
                        ratingCount = item.getInt("rating_count"),
                        createdAt = item.optString("created_at", "")
                    ))
                }
                val total = json.getInt("total")
                Result.success(SchemeListResult(schemes, total))
            } else {
                Result.failure(Exception(json.optString("message", "获取失败")))
            }
        } catch (e: Exception) {
            Log.e("SchemeManager", "获取方案列表失败: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * 获取方案详情
     */
    suspend fun getSchemeDetail(schemeId: Int): Result<SharedSchemeDetail> = withContext(Dispatchers.IO) {
        try {
            val url = "$serverUrl/api/schemes/detail/$schemeId"
            val request = Request.Builder().url(url).get().build()
            val response = client.newCall(request).execute()
            val json = JSONObject(response.body?.string() ?: "")

            if (json.optString("status") == "ok") {
                val schemeJson = json.getJSONObject("scheme")
                Result.success(SharedSchemeDetail(
                    id = schemeJson.getInt("id"),
                    name = schemeJson.getString("name"),
                    authorId = schemeJson.optString("author_id", ""),
                    authorName = schemeJson.optString("author_name", ""),
                    description = schemeJson.optString("description", ""),
                    configJson = schemeJson.optString("config_json", ""),
                    hasCustomBoard = schemeJson.optBoolean("has_custom_board", false),
                    hasCustomPieces = schemeJson.optBoolean("has_custom_pieces", false),
                    downloads = schemeJson.getInt("downloads"),
                    ratingAvg = schemeJson.optDouble("rating_avg", 0.0).toFloat(),
                    ratingCount = schemeJson.getInt("rating_count"),
                    createdAt = schemeJson.optString("created_at", ""),
                    updatedAt = schemeJson.optString("updated_at", "")
                ))
            } else {
                Result.failure(Exception(json.optString("message", "获取失败")))
            }
        } catch (e: Exception) {
            Log.e("SchemeManager", "获取方案详情失败: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * 下载方案ZIP
     */
    suspend fun downloadScheme(schemeId: Int): Result<File> = withContext(Dispatchers.IO) {
        try {
            schemeDir.mkdirs()
            val targetFile = File(schemeDir, "scheme_$schemeId.zip")

            val url = "$serverUrl/api/schemes/download/$schemeId"
            val request = Request.Builder().url(url).get().build()
            val response = client.newCall(request).execute()

            if (response.isSuccessful) {
                response.body?.byteStream()?.use { input ->
                    targetFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                Result.success(targetFile)
            } else {
                Result.failure(Exception("下载失败: ${response.code}"))
            }
        } catch (e: Exception) {
            Log.e("SchemeManager", "下载方案失败: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * 上传方案
     */
    suspend fun uploadScheme(
        scheme: UiScheme,
        boardSkinPath: String?,
        pieceSkinPath: String?,
        backgroundPath: String?,
        username: String,
        password: String,
        description: String = ""
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            // 创建临时ZIP文件
            val tempZip = File(context.cacheDir, "upload_scheme_${System.currentTimeMillis()}.zip")
            createSchemeZip(scheme, boardSkinPath, pieceSkinPath, backgroundPath, tempZip)

            val url = "$serverUrl/api/schemes/upload"
            val multipartBody = okhttp3.MultipartBody.Builder()
                .setType(okhttp3.MultipartBody.FORM)
                .addFormDataPart("name", scheme.name)
                .addFormDataPart("description", description)
                .addFormDataPart("username", username)
                .addFormDataPart("password", password)
                .addFormDataPart("config_json", schemeToJson(scheme))
                .addFormDataPart("file", "scheme.zip",
                    RequestBody.create("application/zip".toMediaType(), tempZip))
                .build()

            val request = Request.Builder().url(url).post(multipartBody).build()
            val response = client.newCall(request).execute()
            val json = JSONObject(response.body?.string() ?: "")

            tempZip.delete()

            if (json.optString("status") == "ok") {
                val schemeId = json.getInt("scheme_id")
                Result.success(schemeId)
            } else {
                Result.failure(Exception(json.optString("message", "上传失败")))
            }
        } catch (e: Exception) {
            Log.e("SchemeManager", "上传方案失败: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * 评分评论方案
     */
    suspend fun rateScheme(
        schemeId: Int,
        username: String,
        password: String,
        rating: Int,
        content: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val url = "$serverUrl/api/schemes/rate/$schemeId"
            val jsonBody = JSONObject()
                .put("username", username)
                .put("password", password)
                .put("rating", rating)
                .put("content", content)
            val requestBody = RequestBody.create("application/json; charset=utf-8".toMediaType(), jsonBody.toString())
            val request = Request.Builder().url(url).post(requestBody).build()
            val response = client.newCall(request).execute()
            val json = JSONObject(response.body?.string() ?: "")

            if (json.optString("status") == "ok") {
                Result.success(Unit)
            } else {
                Result.failure(Exception(json.optString("message", "评论失败")))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 获取方案评论列表
     */
    suspend fun getComments(schemeId: Int, page: Int = 1): Result<List<SchemeComment>> = withContext(Dispatchers.IO) {
        try {
            val url = "$serverUrl/api/schemes/comments/$schemeId?page=$page"
            val request = Request.Builder().url(url).get().build()
            val response = client.newCall(request).execute()
            val json = JSONObject(response.body?.string() ?: "")

            if (json.optString("status") == "ok") {
                val comments = mutableListOf<SchemeComment>()
                val array = json.optJSONArray("comments") ?: org.json.JSONArray()
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    comments.add(SchemeComment(
                        id = item.getInt("id"),
                        schemeId = item.getInt("scheme_id"),
                        userId = item.getString("user_id"),
                        userName = item.optString("user_name", ""),
                        rating = item.getInt("rating"),
                        content = item.optString("content", ""),
                        createdAt = item.optString("created_at", "")
                    ))
                }
                Result.success(comments)
            } else {
                Result.failure(Exception(json.optString("message", "获取失败")))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 获取我上传的方案列表
     */
    suspend fun getMySchemes(username: String, password: String): Result<List<SharedScheme>> = withContext(Dispatchers.IO) {
        try {
            val url = "$serverUrl/api/schemes/my?username=${username}&password=${password}"
            val request = Request.Builder().url(url).get().build()
            val response = client.newCall(request).execute()
            val json = JSONObject(response.body?.string() ?: "")

            if (json.optString("status") == "ok") {
                val schemes = mutableListOf<SharedScheme>()
                val array = json.optJSONArray("schemes") ?: org.json.JSONArray()
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    schemes.add(SharedScheme(
                        id = item.getInt("id"),
                        name = item.getString("name"),
                        authorName = item.optString("author_name", ""),
                        description = item.optString("description", ""),
                        hasCustomBoard = item.optBoolean("has_custom_board", false),
                        hasCustomPieces = item.optBoolean("has_custom_pieces", false),
                        downloads = item.getInt("downloads"),
                        ratingAvg = item.optDouble("rating_avg", 0.0).toFloat(),
                        ratingCount = item.getInt("rating_count"),
                        createdAt = item.optString("created_at", "")
                    ))
                }
                Result.success(schemes)
            } else {
                Result.failure(Exception(json.optString("message", "获取失败")))
            }
        } catch (e: Exception) {
            Log.e("SchemeManager", "获取我的方案失败: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * 删除我的方案
     */
    suspend fun deleteScheme(schemeId: Int, username: String, password: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val url = "$serverUrl/api/schemes/delete/$schemeId"
            val jsonBody = JSONObject()
                .put("username", username)
                .put("password", password)
            val requestBody = RequestBody.create("application/json; charset=utf-8".toMediaType(), jsonBody.toString())
            val request = Request.Builder().url(url).post(requestBody).build()
            val response = client.newCall(request).execute()
            val json = JSONObject(response.body?.string() ?: "")

            if (json.optString("status") == "ok") {
                Result.success(Unit)
            } else {
                Result.failure(Exception(json.optString("message", "删除失败")))
            }
        } catch (e: Exception) {
            Log.e("SchemeManager", "删除方案失败: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * 为方案点赞（使用评分API，评分固定为5）
     */
    suspend fun likeScheme(schemeId: Int, username: String, password: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val url = "$serverUrl/api/schemes/rate/$schemeId"
            val jsonBody = JSONObject()
                .put("username", username)
                .put("password", password)
                .put("rating", 5)
                .put("content", "")
            val requestBody = RequestBody.create("application/json; charset=utf-8".toMediaType(), jsonBody.toString())
            val request = Request.Builder().url(url).post(requestBody).build()
            val response = client.newCall(request).execute()
            val json = JSONObject(response.body?.string() ?: "")

            if (json.optString("status") == "ok") {
                Result.success(Unit)
            } else {
                Result.failure(Exception(json.optString("message", "点赞失败")))
            }
        } catch (e: Exception) {
            Log.e("SchemeManager", "点赞失败: ${e.message}")
            Result.failure(e)
        }
    }

    // ─── 本地方案应用 ───

    /**
     * 方案应用结果
     */
    data class SchemeApplyResult(
        val scheme: UiScheme?,
        val boardId: Int,
        val pieceId: Int,
        val backgroundId: Int
    )

    /**
     * 解压并应用下载的方案
     * @return 返回方案应用结果
     */
    fun applyDownloadedScheme(zipFile: File, settingsManager: com.sojourners.xiangqi.data.settings.SettingsManager): SchemeApplyResult {
        try {
            // 解压到临时目录
            val tempDir = File(context.cacheDir, "temp_scheme_${System.currentTimeMillis()}")
            tempDir.mkdirs()

            java.util.zip.ZipFile(zipFile).use { zip ->
                // 解压所有文件
                zip.entries().asSequence().forEach { entry ->
                    val file = File(tempDir, entry.name)
                    if (entry.isDirectory) {
                        file.mkdirs()
                    } else {
                        file.parentFile?.mkdirs()
                        zip.getInputStream(entry).use { input ->
                            file.outputStream().use { output ->
                                input.copyTo(output)
                            }
                        }
                    }
                }
            }

            // 读取配置
            val configFile = File(tempDir, "config.json")
            if (!configFile.exists()) {
                tempDir.deleteRecursively()
                return SchemeApplyResult(null, 0, 0, 0)
            }

            val configStr = configFile.readText()
            val json = JSONObject(configStr)

            // 检查是否有自定义棋盘（有文件=自定义）
            var newBoardId = json.optInt("boardThemeId", 1)
            val boardFile = File(tempDir, "board.png")
            if (boardFile.exists()) {
                // 创建新的用户棋盘皮肤
                newBoardId = settingsManager.nextUserBoardId
                val boardDir = File(context.filesDir, "skins/user_board_$newBoardId")
                boardDir.mkdirs()
                boardFile.copyTo(File(boardDir, "board.png"), overwrite = true)

                // 获取棋盘尺寸
                val options = android.graphics.BitmapFactory.Options()
                options.inJustDecodeBounds = true
                android.graphics.BitmapFactory.decodeFile(boardFile.absolutePath, options)

                val skinConfig = com.sojourners.xiangqi.ui.theme.SkinConfig(
                    id = newBoardId,
                    name = "下载棋盘${newBoardId - 99}",
                    boardWidth = options.outWidth,
                    boardHeight = options.outHeight,
                    pieceSize = 80,
                    isUserSkin = true,
                    path = boardDir.absolutePath
                )
                settingsManager.userBoardSkins = settingsManager.userBoardSkins + skinConfig
                settingsManager.nextUserBoardId = newBoardId + 1
            }

            // 检查是否有自定义棋子（有文件=自定义）
            var newPieceId = json.optInt("pieceThemeId", 1)
            val piecesDir = File(tempDir, "pieces")
            if (piecesDir.exists()) {
                // 检查是否有完整的14个棋子文件
                val requiredPieces = com.sojourners.xiangqi.ui.theme.BuiltInSkins.REQUIRED_PIECE_FILES
                val hasAllPieces = requiredPieces.all { code ->
                    File(piecesDir, "$code.svg").exists() || File(piecesDir, "$code.png").exists()
                }

                if (hasAllPieces) {
                    newPieceId = settingsManager.nextUserPieceId
                    val targetPiecesDir = File(context.filesDir, "skins/user_piece_$newPieceId")
                    targetPiecesDir.mkdirs()

                    piecesDir.listFiles()?.forEach { pieceFile ->
                        pieceFile.copyTo(File(targetPiecesDir, pieceFile.name), overwrite = true)
                    }

                    val skinConfig = com.sojourners.xiangqi.ui.theme.SkinConfig(
                        id = newPieceId,
                        name = "下载棋子${newPieceId - 99}",
                        boardWidth = 0,
                        boardHeight = 0,
                        pieceSize = 80,
                        isUserSkin = true,
                        path = targetPiecesDir.absolutePath
                    )
                    settingsManager.userPieceSkins = settingsManager.userPieceSkins + skinConfig
                    settingsManager.nextUserPieceId = newPieceId + 1
                }
            }

            // 检查是否有自定义背景（有文件=自定义）
            var newBackgroundId = json.optInt("backgroundId", 14)
            val bgFile = File(tempDir, "background.png")
            if (bgFile.exists()) {
                // 创建新的用户背景
                newBackgroundId = settingsManager.nextUserBackgroundId
                val bgDir = File(context.filesDir, "skins/user_background_$newBackgroundId")
                bgDir.mkdirs()
                bgFile.copyTo(File(bgDir, "background.png"), overwrite = true)

                val bgConfig = com.sojourners.xiangqi.ui.theme.BackgroundConfig(
                    id = newBackgroundId,
                    name = "下载背景${newBackgroundId - 199}",
                    path = bgDir.absolutePath,
                    isUserBackground = true
                )
                settingsManager.userBackgrounds = settingsManager.userBackgrounds + bgConfig
                settingsManager.nextUserBackgroundId = newBackgroundId + 1
            }

            // 更新方案配置
            val newSchemeId = settingsManager.nextUiSchemeId
            settingsManager.nextUiSchemeId = newSchemeId + 1
            json.put("id", newSchemeId)
            json.put("isBuiltin", false)
            json.put("boardThemeId", newBoardId)
            json.put("pieceThemeId", newPieceId)
            json.put("backgroundId", newBackgroundId)

            val scheme = jsonToScheme(json, "")

            // 清理临时目录
            tempDir.deleteRecursively()

            return SchemeApplyResult(scheme, newBoardId, newPieceId, newBackgroundId)
        } catch (e: Exception) {
            Log.e("SchemeManager", "应用方案失败: ${e.message}")
            return SchemeApplyResult(null, 0, 0, 0)
        }
    }

    /**
     * 分配新的本地方案ID
     */
    fun allocateNewSchemeId(): Int {
        val userSchemesDir = File(context.filesDir, "user_schemes")
        if (!userSchemesDir.exists()) return 100
        val existingIds = userSchemesDir.listFiles()
            ?.mapNotNull { it.name.substringAfter("scheme_").toIntOrNull() }
            ?: emptyList()
        return (existingIds.maxOrNull() ?: 99) + 1
    }

    // ─── 辅助方法 ───

    private fun createSchemeZip(scheme: UiScheme, boardSkinPath: String?, pieceSkinPath: String?, backgroundPath: String?, targetFile: File) {
        java.util.zip.ZipOutputStream(targetFile.outputStream()).use { zip ->
            val configJson = schemeToJson(scheme)
            zip.putNextEntry(java.util.zip.ZipEntry("config.json"))
            zip.write(configJson.toByteArray())
            zip.closeEntry()

            val metadata = JSONObject().put("name", scheme.name).put("description", "")
            zip.putNextEntry(java.util.zip.ZipEntry("metadata.json"))
            zip.write(metadata.toString().toByteArray())
            zip.closeEntry()

            // 打包棋盘（如果有自定义棋盘）
            if (boardSkinPath != null && scheme.boardThemeId >= 100) {
                val boardFile = File(boardSkinPath, "board.png")
                if (boardFile.exists()) {
                    zip.putNextEntry(java.util.zip.ZipEntry("board.png"))
                    boardFile.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }

            // 打包棋子（如果有自定义棋子）
            if (pieceSkinPath != null && scheme.pieceThemeId >= 100) {
                val piecesDir = File(pieceSkinPath)
                if (piecesDir.exists() && piecesDir.isDirectory) {
                    piecesDir.listFiles()?.forEach { pieceFile ->
                        // 只打包棋子文件（wk.svg, wa.svg 等）
                        val name = pieceFile.name.lowercase()
                        if (name.endsWith(".svg") || name.endsWith(".png")) {
                            zip.putNextEntry(java.util.zip.ZipEntry("pieces/${pieceFile.name}"))
                            pieceFile.inputStream().use { it.copyTo(zip) }
                            zip.closeEntry()
                        }
                    }
                }
            }

            // 打包背景（如果有自定义背景，ID >= 200）
            if (backgroundPath != null && scheme.backgroundId >= 200) {
                val bgFile = File(backgroundPath, "background.png")
                if (bgFile.exists()) {
                    zip.putNextEntry(java.util.zip.ZipEntry("background.png"))
                    bgFile.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }

    private fun schemeToJson(scheme: UiScheme): String {
        return JSONObject()
            .put("id", scheme.id)
            .put("name", scheme.name)
            .put("isBuiltin", scheme.isBuiltin)
            .put("appThemeStyle", scheme.appThemeStyle)
            .put("customPrimaryColor", scheme.customPrimaryColor)
            .put("boardThemeId", scheme.boardThemeId)
            .put("pieceThemeId", scheme.pieceThemeId)
            .put("pieceScale", scheme.pieceScale)
            .put("pieceOffsetX", scheme.pieceOffsetX)
            .put("pieceOffsetY", scheme.pieceOffsetY)
            .put("boardScale", scheme.boardScale)
            .put("boardOpacity", scheme.boardOpacity)
            .put("boardCornerRadius", scheme.boardCornerRadius)
            .put("backgroundId", scheme.backgroundId)
            .put("backgroundOpacity", scheme.backgroundOpacity)
            .put("topBarOpacity", scheme.topBarOpacity)
            .put("bottomBarOpacity", scheme.bottomBarOpacity)
            .put("infoPanelOpacity", scheme.infoPanelOpacity)
            .toString()
    }

    private fun jsonToScheme(json: JSONObject, path: String): UiScheme {
        return UiScheme(
            id = json.getInt("id"),
            name = json.getString("name"),
            isBuiltin = json.optBoolean("isBuiltin", false),
            appThemeStyle = json.optInt("appThemeStyle", 0),
            customPrimaryColor = json.optString("customPrimaryColor", "#9B7653"),
            boardThemeId = json.optInt("boardThemeId", 1),
            pieceThemeId = json.optInt("pieceThemeId", 1),
            pieceScale = json.optDouble("pieceScale", 0.9).toFloat(),
            pieceOffsetX = json.optDouble("pieceOffsetX", 0.0).toFloat(),
            pieceOffsetY = json.optDouble("pieceOffsetY", 0.0).toFloat(),
            boardScale = json.optDouble("boardScale", 1.0).toFloat(),
            boardOpacity = json.optDouble("boardOpacity", 1.0).toFloat(),
            boardCornerRadius = json.optInt("boardCornerRadius", 16),
            backgroundId = json.optInt("backgroundId", 14),
            backgroundOpacity = json.optDouble("backgroundOpacity", 0.7).toFloat(),
            topBarOpacity = json.optDouble("topBarOpacity", 0.0).toFloat(),
            bottomBarOpacity = json.optDouble("bottomBarOpacity", 0.0).toFloat(),
            infoPanelOpacity = json.optDouble("infoPanelOpacity", 0.0).toFloat()
        )
    }
}

// ─── 数据类 ───

data class SchemeListResult(
    val schemes: List<SharedScheme>,
    val total: Int
)

data class SharedScheme(
    val id: Int,
    val name: String,
    val authorName: String,
    val description: String,
    val hasCustomBoard: Boolean = false,
    val hasCustomPieces: Boolean = false,
    val downloads: Int,
    val ratingAvg: Float,
    val ratingCount: Int,
    val createdAt: String
)

data class SharedSchemeDetail(
    val id: Int,
    val name: String,
    val authorId: String,
    val authorName: String,
    val description: String,
    val configJson: String,
    val hasCustomBoard: Boolean,
    val hasCustomPieces: Boolean,
    val downloads: Int,
    val ratingAvg: Float,
    val ratingCount: Int,
    val createdAt: String,
    val updatedAt: String
)

data class SchemeComment(
    val id: Int,
    val schemeId: Int,
    val userId: String,
    val userName: String,
    val rating: Int,
    val content: String,
    val createdAt: String
)