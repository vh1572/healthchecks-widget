package io.hcwidget

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private object Vault {
    private const val alias = "hc-widget"
    private const val provider = "AndroidKeyStore"

    @Synchronized
    private fun secret(): SecretKey {
        val store = KeyStore.getInstance(provider).apply { load(null) }
        return store.getKey(alias, null) as? SecretKey ?: KeyGenerator.getInstance("AES", provider).run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build())
            generateKey()
        }
    }

    fun seal(key: String) = Cipher.getInstance("AES/GCM/NoPadding").run {
        init(Cipher.ENCRYPT_MODE, secret())
        Base64.encodeToString(iv + doFinal(key.toByteArray()), Base64.NO_WRAP)
    }

    fun open(value: String) = Cipher.getInstance("AES/GCM/NoPadding").run {
        val bytes = Base64.decode(value, Base64.NO_WRAP)
        init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, bytes, 0, 12))
        String(doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
    }
}

fun projectId(key: String): String = Base64.encodeToString(
    MessageDigest.getInstance("SHA-256").digest(key.toByteArray()), Base64.URL_SAFE or Base64.NO_WRAP
)

class Store(context: Context) {
    private val prefs = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)
    fun project(id: Int) = prefs.getString("widget.$id", null)
    fun widgets(project: String) = prefs.all.filter { it.key.startsWith("widget.") && it.value == project }
        .keys.map { it.substringAfter('.').toInt() }
    fun details(id: Int) = prefs.getBoolean("details.$id", false)
    fun toggle(id: Int) = prefs.edit().putBoolean("details.$id", !details(id)).apply()
    fun label(p: String) = prefs.getString("$p.label", null) ?: "Healthchecks"
    fun alerts(p: String) = prefs.getBoolean("$p.alerts", false)
    fun error(p: String) = prefs.getString("$p.error", null)
    fun key(p: String) = Vault.open(requireNotNull(prefs.getString("$p.key", null)))
    fun snapshot(p: String) = prefs.getString("$p.data", null)?.let { parse(it) }
    fun previous(p: String) = prefs.getString("$p.alertData", null)?.let { parse(it) }

    fun configure(id: Int, key: String, label: String, enabled: Boolean) {
        val p = projectId(key)
        prefs.edit().putString("widget.$id", p).putString("$p.key", Vault.seal(key))
            .putString("$p.label", label).putBoolean("$p.alerts", enabled).apply()
    }

    fun failure(p: String, message: String) = prefs.edit().putString("$p.error", message).apply()
    fun save(p: String, result: Snapshot, evaluated: Boolean) {
        val data = result.encode()
        prefs.edit().putString("$p.data", data).remove("$p.error")
            .putString("$p.alertData", if (evaluated) data else null).apply()
    }

    fun remove(id: Int) = prefs.edit().remove("widget.$id").remove("details.$id").apply()
    fun clear(p: String) {
        val edit = prefs.edit()
        prefs.all.keys.filter { it.startsWith("$p.") }.forEach { edit.remove(it) }
        edit.apply()
    }
}
