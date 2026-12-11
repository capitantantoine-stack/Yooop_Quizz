package com.example.yooopquizz

import org.json.JSONObject
import java.util.UUID

object PlayerApi {
    /** Rejoint une partie et renvoie le jeton du joueur. Lève une exception avec un message lisible sinon. */
    suspend fun join(code: String, name: String): String {
        val n = name.trim()
        if (n.isEmpty() || n.length > 20) throw Exception("Nom invalide (1 à 20 caractères).")
        val pub = Db.get("games/$code/pub") as? JSONObject ?: throw Exception("Code de partie inconnu.")
        if (pub.optString("phase") == "FINISHED") throw Exception("Cette partie est terminée.")
        val token = UUID.randomUUID().toString()
        // Réservation atomique du nom : échoue si quelqu'un l'a déjà pris (sans tenir compte des majuscules).
        if (!Db.put("games/$code/names/${Db.nameKey(n)}", JSONObject.quote(token), onlyIfAbsent = true))
            throw Exception("Ce nom est déjà pris, choisissez-en un autre.")
        Db.put("games/$code/players/$token", JSONObject().put("name", n).toString())
        return token
    }

    /** Une seule réponse possible par question et par partie (écriture refusée si déjà présente). */
    suspend fun answer(code: String, token: String, q: Int, series: Int, text: String) {
        Db.put("games/$code/answers/$token/${q}_$series", JSONObject.quote(text.trim().take(100)), onlyIfAbsent = true)
    }
}
