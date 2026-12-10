package com.azeitao.vinyuimusic.data.preferences

import android.content.Context

private const val PREF = "Soulseek"

// Minting an account is read-modify-write: two concurrent callers each read
// "no credentials", generate a DIFFERENT account, and apply() leaves the last
// writer's pair while both callers keep using their own — the app then logs in
// as an identity that is not the persisted one. Serialize + re-read inside the
// lock so the second caller adopts the first one's account.
private val lock = Any()

/**
 * This install's own Soulseek account, created on first use: the server registers
 * an unknown name on its first login. One account per install, because a name can
 * be online only once (a shared login kicks the other users off).
 */
fun soulseekCredentials(context: Context): Pair<String, String> {
    val p = context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    val user = p.getString("username", null)
    val pass = p.getString("password", null)
    if (!user.isNullOrBlank() && !pass.isNullOrBlank()) return user to pass
    synchronized(lock) {
        // Re-read INSIDE the lock: a concurrent call may just have minted one.
        val existingUser = p.getString("username", null)
        val existingPass = p.getString("password", null)
        if (!existingUser.isNullOrBlank() && !existingPass.isNullOrBlank()) {
            return existingUser to existingPass
        }
        val rnd = java.security.SecureRandom()
        fun token(n: Int) = (1..n).map { "abcdefghijklmnopqrstuvwxyz0123456789"[rnd.nextInt(36)] }.joinToString("")
        val created = "spotui-${token(10)}" to token(24)
        p.edit()
            .putString("username", created.first)
            .putString("password", created.second)
            // Credential: commit() so a kill right after minting can't leave the
            // next launch with half of the pair (apply() is async).
            .commit()
        return created
    }
}

/** Forget the account (e.g. its name was rejected) so the next use makes a new one. */
fun resetSoulseekCredentials(context: Context) = synchronized(lock) {
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
        .remove("username").remove("password").apply()
}

/** User switch for the Soulseek fallback (Settings). On by default. */
fun isSoulseekEnabled(context: Context): Boolean =
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean("enabled", true)

fun setSoulseekEnabled(context: Context, enabled: Boolean) {
    context.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean("enabled", enabled).apply()
}
