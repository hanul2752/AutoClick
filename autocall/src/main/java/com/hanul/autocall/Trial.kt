package com.hanul.autocall

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * 사용 기간 (선우 12-19): 처음 설치하면 코드가 있어야 시작 버튼이 눌린다. 코드는 선우가 발급하고(서명),
 * 앱은 공개 열쇠로 확인한다 ([TrialCore]). 기간이 없거나 끝나면 시작만 막고 다른 화면은 그대로 본다.
 * 코드 요청·수령은 구글 시트 접수함(Apps Script)으로 한다. 사용자는 구글 계정이 필요 없다.
 */
object Trial {
    private const val ENDPOINT =
        "https://script.google.com/macros/s/AKfycbzHkv2fIdTt0fgqG1vx5BR3Yg4sHdGb7g4wOjBh4HcfvIfNWp1dVDPn4GT_-67NLZ73/exec"
    private const val CHANNEL = "trial"
    const val EXTRA_CODE_SCREEN = "codeScreen"

    sealed class Status {
        object NeedCode : Status()
        class Expired(val lastDay: Int) : Status()
        class Active(val remaining: Int, val lastDay: Int) : Status()
        object Tampered : Status()
    }

    private class Saved(val lastDay: Int, val seenMs: Long)

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("t", Context.MODE_PRIVATE)
    private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, ".t")

    /** 기기 번호 16자리(16진수). 사용자가 입력하지 않는다. */
    fun deviceHex(ctx: Context): String {
        val id = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: ""
        return TrialCore.deviceHex(id)
    }

    private fun mac(ctx: Context, body: String): String {
        val m = Mac.getInstance("HmacSHA256")
        m.init(SecretKeySpec((deviceHex(ctx) + "|t1").toByteArray(), "HmacSHA256"))
        return m.doFinal(body.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
    }

    @Synchronized
    private fun load(ctx: Context): Saved {
        val p = sp(ctx)
        var d = p.getInt("d", -1)
        var s = p.getLong("s", 0L)
        runCatching {
            val parts = file(ctx).readText().split("|")
            if (parts.size == 3 && mac(ctx, parts[0] + "|" + parts[1]) == parts[2]) {
                d = maxOf(d, parts[0].toInt())
                s = maxOf(s, parts[1].toLong())
            }
        }
        return Saved(d, s)
    }

    @Synchronized
    private fun store(ctx: Context, lastDay: Int, seenMs: Long) {
        sp(ctx).edit().putInt("d", lastDay).putLong("s", seenMs).apply()
        val body = "$lastDay|$seenMs"
        runCatching { file(ctx).writeText(body + "|" + mac(ctx, body)) }
    }

    /** 지금 시각. 한 번 본 시각보다 뒤로 가지 않는다 (시계를 뒤로 돌려 기간을 늘리는 것 방지). */
    @Synchronized
    private fun now(ctx: Context): Long {
        val s = load(ctx)
        val t = maxOf(System.currentTimeMillis(), s.seenMs)
        if (t - s.seenMs > 60_000L) store(ctx, s.lastDay, t)
        return t
    }

    fun today(ctx: Context): Int = TrialCore.dayOf(now(ctx))

    fun status(ctx: Context): Status {
        if (!Integrity.ok(ctx)) return Status.Tampered
        val s = load(ctx)
        if (s.lastDay < 0) return Status.NeedCode
        val rem = TrialCore.remaining(s.lastDay, TrialCore.dayOf(now(ctx)))
        return if (rem >= 1) Status.Active(rem, s.lastDay) else Status.Expired(s.lastDay)
    }

    fun canRun(ctx: Context): Boolean = status(ctx) is Status.Active

    /** 코드를 적용한다. 돌려주는 값: 적용됐으면 null, 아니면 사용자에게 보일 글. */
    fun apply(ctx: Context, text: String): String? {
        val code = TrialCore.parse(text, deviceHex(ctx)) ?: return "코드가 맞지 않습니다"
        val s = load(ctx)
        if (code.lastDay < TrialCore.dayOf(now(ctx))) return "이미 끝난 코드입니다"
        store(ctx, maxOf(s.lastDay, code.lastDay), s.seenMs)
        sp(ctx).edit().remove("pending").apply()
        return null
    }

    fun hasPending(ctx: Context) = sp(ctx).getBoolean("pending", false)
    fun savedPhone(ctx: Context) = sp(ctx).getString("phone", "") ?: ""

    // region 접수함 통신 (백그라운드 스레드)
    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "BaroCall")
        return c
    }

    /** 서버 시각으로 '본 시각'을 바로잡는다. 시계를 앞으로 돌렸다 되돌린 경우 풀린다. */
    private fun syncDate(ctx: Context, c: HttpURLConnection) {
        val d = c.date
        if (d > 0) store(ctx, load(ctx).lastDay, d)
    }

    /** 코드 요청: 휴대폰 번호와 기기 번호, 종류(체험 'trial' / 30일 '30')를 접수함에 보낸다. */
    fun request(ctx: Context, phone: String, kind: String, done: (Boolean) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            val ok = runCatching {
                val body = JSONObject().put("action", "request").put("phone", phone)
                    .put("device", deviceHex(app)).put("kind", kind).toString()
                val c = open(ENDPOINT)
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "text/plain; charset=utf-8")
                c.outputStream.use { it.write(body.toByteArray()) }
                val txt = c.inputStream.bufferedReader().readText()
                syncDate(app, c)
                c.disconnect()
                JSONObject(txt).optBoolean("ok", false)
            }.getOrDefault(false)
            if (ok) sp(app).edit().putBoolean("pending", true).putString("phone", phone).apply()
            done(ok)
        }.start()
    }

    /** 발급된 코드가 왔는지 확인하고 있으면 적용한다. [done]: 새로 적용됐으면 true. */
    fun poll(ctx: Context, done: (Boolean) -> Unit = {}) {
        val app = ctx.applicationContext
        Thread {
            val applied = runCatching {
                val c = open("$ENDPOINT?action=poll&device=" + URLEncoder.encode(deviceHex(app), "UTF-8"))
                val txt = c.inputStream.bufferedReader().readText()
                syncDate(app, c)
                c.disconnect()
                val code = JSONObject(txt).optString("code", "")
                if (code.isEmpty()) false else {
                    val before = load(app).lastDay
                    apply(app, code) == null && load(app).lastDay > before
                }
            }.getOrDefault(false)
            done(applied)
        }.start()
    }
    // endregion

    // region 만료 3일 전부터 하루 한 번(그날 첫 실행) 알림
    fun maybeNotify(ctx: Context) {
        val st = status(ctx) as? Status.Active ?: return
        if (st.remaining > 3) return
        val today = today(ctx)
        val p = sp(ctx)
        if (p.getInt("nd", -1) == today) return
        p.edit().putInt("nd", today).apply()
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "사용 기간 알림", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            ctx, 7, Intent(ctx, MainActivity::class.java).putExtra(EXTRA_CODE_SCREEN, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = if (st.remaining == 1) "오늘까지 사용할 수 있습니다 (${TrialCore.format(st.lastDay)})"
        else "사용 기간이 ${st.remaining}일 남았습니다 (${TrialCore.format(st.lastDay)}까지)"
        val n = android.app.Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("바로콜")
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(7, n) }
    }
    // endregion
}

/** 설치된 앱이 선우가 서명한 그 앱인지 확인한다. 고쳐서 다시 서명한 앱은 시작이 막힌다. */
object Integrity {
    // 릴리스 서명 인증서 SHA-256 (조각으로 나눠 둔다)
    private val EXPECTED = listOf("ee636b09bd68cb9d", "3c1ceee58290c906", "fbb24e2ee28cf738", "ea6770ba50a45356").joinToString("")
    @Volatile private var cached: Boolean? = null

    fun ok(ctx: Context): Boolean {
        cached?.let { return it }
        val r = runCatching {
            val pi = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val sigs = pi.signingInfo?.apkContentsSigners ?: return@runCatching true
            sigs.any { s ->
                MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) } == EXPECTED
            }
        }.getOrDefault(true) // 읽지 못하면 막지 않는다 (정상 사용자 보호)
        cached = r
        return r
    }
}
