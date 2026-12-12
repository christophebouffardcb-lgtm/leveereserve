package com.example.fieldapp.drive

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.edit
import com.example.fieldapp.data.Appareil
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.signin.GoogleSignIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DriveFile(
    val id: String,
    val name: String,
    val mimeType: String,
    val modifiedTime: String
)

class DriveUploader(private val context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val http = OkHttpClient()

    private suspend fun accessToken(): String? = withContext(Dispatchers.IO) {
        val account = GoogleSignIn.getLastSignedInAccount(context) ?: return@withContext null
        val accountName = account.email ?: return@withContext null
        GoogleAuthUtil.getToken(context, accountName, "oauth2:$SCOPE")
    }

    private suspend fun driveFolderId(token: String, folderName: String, prefsKey: String): String =
        withContext(Dispatchers.IO) {
            prefs.getString(prefsKey, null)?.let { return@withContext it }
            val query = "name='$folderName' and mimeType='application/vnd.google-apps.folder' and trashed=false"
            val listUrl = "https://www.googleapis.com/drive/v3/files?q=${java.net.URLEncoder.encode(query, "UTF-8")}&fields=files(id,name)"
            val listRequest = Request.Builder()
                .url(listUrl)
                .header("Authorization", "Bearer $token")
                .build()
            http.newCall(listRequest).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val existing = JSONObject(body).optJSONArray("files")?.optJSONObject(0)?.optString("id")
                if (!existing.isNullOrEmpty()) {
                    prefs.edit { putString(prefsKey, existing) }
                    return@withContext existing
                }
            }
            val meta = JSONObject().put("name", folderName)
                .put("mimeType", "application/vnd.google-apps.folder")
            val createRequest = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files")
                .header("Authorization", "Bearer $token")
                .post(meta.toString().toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(createRequest).execute().use { resp ->
                if (!resp.isSuccessful) throw Exception("Création dossier Drive échouée: ${resp.code}")
                val folderId = JSONObject(resp.body?.string().orEmpty()).getString("id")
                prefs.edit { putString(prefsKey, folderId) }
                folderId
            }
        }

    private suspend fun upload(token: String, folderId: String, fileName: String, mimeType: String, bytes: ByteArray): String =
        withContext(Dispatchers.IO) {
            val meta = JSONObject()
                .put("name", fileName)
                .put("parents", JSONArray().put(folderId))
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("metadata", null, meta.toString().toRequestBody("application/json".toMediaType()))
                .addFormDataPart("file", fileName, bytes.toRequestBody(mimeType.toMediaType()))
                .build()
            val request = Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name")
                .header("Authorization", "Bearer $token")
                .post(multipart)
                .build()
            http.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw Exception("Upload Drive échoué: ${resp.code} ${resp.body?.string()}")
                JSONObject(resp.body?.string().orEmpty()).getString("id")
            }
        }

    suspend fun listDepotFiles(): List<DriveFile> = withContext(Dispatchers.IO) {
        val token = accessToken() ?: throw Exception("Non connecté à Google")
        val folderId = driveFolderId(token, FOLDER_DEPOT, KEY_DEPOT_ID)
        val query = "'$folderId' in parents and trashed=false and (mimeType='text/csv' or name ends with '.csv' or name ends with '.xlsx' or mimeType='application/vnd.openxmlformats-officedocument.spreadsheetml.sheet')"
        val url = "https://www.googleapis.com/drive/v3/files?q=${java.net.URLEncoder.encode(query, "UTF-8")}&fields=files(id,name,mimeType,modifiedTime)&orderBy=modifiedTime desc"
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw Exception("Liste Drive échouée: ${resp.code}")
            val files = JSONObject(resp.body?.string().orEmpty()).optJSONArray("files") ?: return@withContext emptyList<DriveFile>()
            (0 until files.length()).map { i ->
                val f = files.getJSONObject(i)
                DriveFile(f.getString("id"), f.getString("name"), f.optString("mimeType"), f.optString("modifiedTime"))
            }
        }
    }

    suspend fun downloadFile(fileId: String): ByteArray = withContext(Dispatchers.IO) {
        val token = accessToken() ?: throw Exception("Non connecté à Google")
        val request = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
            .header("Authorization", "Bearer $token")
            .build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw Exception("Téléchargement Drive échoué: ${resp.code}")
            resp.body?.bytes() ?: throw Exception("Fichier vide")
        }
    }

    suspend fun exportCsv(appareils: List<Appareil>): String {
        val token = accessToken() ?: throw Exception("Non connecté à Google")
        val folderId = driveFolderId(token, FOLDER_RETOUR, KEY_RETOUR_ID)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val csv = buildString {
            append("Nom;Adresse;Latitude;Longitude;Statut;Technicien;Index compteur;Date du levé;Commentaire\n")
            appareils.forEach { a ->
                appendLine(listOf(a.nom, a.adresse, a.latitude, a.longitude, a.statut, a.technicien, a.indexCompteur, a.dateLeve, a.commentaire)
                    .joinToString(";") { it.toString().replace(";", ",") })
            }
        }.toByteArray(Charsets.UTF_8)
        return upload(token, folderId, "retour_techniciens_$stamp.csv", "text/csv", csv)
    }

    suspend fun exportPdf(appareils: List<Appareil>): String {
        val token = accessToken() ?: throw Exception("Non connecté à Google")
        val folderId = driveFolderId(token, FOLDER_RETOUR, KEY_RETOUR_ID)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val pdfBytes = buildPdf(appareils, stamp)
        return upload(token, folderId, "retour_techniciens_$stamp.pdf", "application/pdf", pdfBytes)
    }

    private fun buildPdf(appareils: List<Appareil>, stamp: String): ByteArray {
        val doc = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = doc.startPage(pageInfo)
        val canvas = page.canvas
        val title = Paint().apply { textSize = 16f; isFakeBoldText = true }
        val cell = Paint().apply { textSize = 10f }
        canvas.drawText("Retour techniciens - levés de réserves - $stamp", 40f, 40f, title)
        var y = 70f
        canvas.drawText("Nom | Statut | Technicien | Index | Date", 40f, y, title)
        y += 18f
        appareils.forEach { a ->
            if (y > 800f) return@forEach
            canvas.drawText("${a.nom} | ${a.statut} | ${a.technicien} | ${a.indexCompteur} | ${a.dateLeve}", 40f, y, cell)
            y += 16f
        }
        doc.finishPage(page)
        val out = ByteArrayOutputStream()
        doc.writeTo(out)
        doc.close()
        return out.toByteArray()
    }

    companion object {
        private const val PREFS = "drive_prefs"
        private const val KEY_DEPOT_ID = "depot_folder_id"
        private const val KEY_RETOUR_ID = "retour_folder_id"
        const val FOLDER_DEPOT = "DepotReserves"
        const val FOLDER_RETOUR = "RetourTechniciens"
        private const val SCOPE = "https://www.googleapis.com/auth/drive"
    }
}
