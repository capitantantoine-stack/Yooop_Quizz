package com.example.yooopquizz

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONTokener
import java.net.HttpURLConnection
import java.net.URL

/** Accès minimal à Firebase Realtime Database via son API REST (aucun SDK, aucun serveur à héberger). */
object Db {
    private class Result(val code: Int, val body: String)

    private suspend fun call(method: String, path: String, body: String? = null, onlyIfAbsent: Boolean = false): Result =
        withContext(Dispatchers.IO) {
            if (Config.DB_URL.contains("VOTRE-PROJET")) throw Exception("Adresse de la base non configurée (Config.kt).")
            val c = URL("${Config.DB_URL.trimEnd('/')}/$path.json").openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 8000; c.readTimeout = 8000; c.requestMethod = method
                if (onlyIfAbsent) c.setRequestProperty("if-match", "null_etag")   // écrit seulement si l'emplacement est vide
                if (body != null) {
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/json")
                    c.outputStream.use { it.write(body.toByteArray()) }
                }
                val code = c.responseCode
                val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                Result(code, text)
            } finally { c.disconnect() }
        }

    /** Lit un nœud : JSONObject / JSONArray / valeur simple, ou null s'il n'existe pas. */
    suspend fun get(path: String): Any? {
        val r = call("GET", path)
        if (r.code != 200) throw Exception("Lecture refusée (${r.code}) : vérifiez les règles de la base.")
        return JSONTokener(r.body).nextValue().takeIf { it != JSONObject.NULL }
    }

    /** Écrit un nœud (json = texte JSON). Avec onlyIfAbsent : renvoie false si l'emplacement est déjà pris. */
    suspend fun put(path: String, json: String, onlyIfAbsent: Boolean = false): Boolean {
        val r = call("PUT", path, json, onlyIfAbsent)
        if (r.code == 412) return false
        if (r.code != 200) throw Exception("Écriture refusée (${r.code}) : vérifiez les règles de la base.")
        return true
    }

    suspend fun delete(path: String) { call("DELETE", path) }

    /** Clé Firebase valide dérivée d'un nom (insensible à la casse). */
    fun nameKey(n: String) = n.trim().lowercase().toByteArray().joinToString("") { "%02x".format(it) }
}
