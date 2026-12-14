package kr.busalarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

// 알림이 진행되는 동안만 도는 포그라운드 서비스: 20초마다 버스 위치를 조회하고 조건이 되면 진동
class WatchService : Service() {

    companion object {
        private const val ACTION_START = "kr.busalarm.START"
        private const val ACTION_BOARDED = "kr.busalarm.BOARDED"
        private const val EXTRA_WATCH = "watch"
        private const val EXTRA_VEHICLE = "vehicle"
        private const val CH_WATCH = "watch"
        private const val CH_ALERT = "alert"
        private const val ID_ONGOING = 1
        private const val ID_ALERT = 2
        const val POLL_MS = 20_000L
        private const val MAX_MS = 3 * 60 * 60 * 1000L
        val PATTERN = longArrayOf(0, 700, 250, 700, 250, 1200)

        fun start(ctx: Context, w: Watch) {
            val i = Intent(ctx, WatchService::class.java).setAction(ACTION_START)
                .putExtra(EXTRA_WATCH, Store.watchToJson(w).toString())
            ctx.startForegroundService(i)
        }

        fun boarded(ctx: Context, vehicle: String) {
            val i = Intent(ctx, WatchService::class.java).setAction(ACTION_BOARDED).putExtra(EXTRA_VEHICLE, vehicle)
            ctx.startForegroundService(i)
        }

        fun stop(ctx: Context) {
            val store = Store(ctx)
            store.saveWatch(null)
            store.saveStatus(Status(phase = "idle", message = "중지됨", updatedAt = System.currentTimeMillis()))
            ctx.stopService(Intent(ctx, WatchService::class.java))
        }

        fun vibrate(ctx: Context) {
            val vib: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
                ctx.getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            @Suppress("DEPRECATION")
            vib.vibrate(VibrationEffect.createWaveform(PATTERN, -1), attrs)
        }
    }

    private lateinit var store: Store
    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    private var wakeLock: PowerManager.WakeLock? = null

    private val tick = object : Runnable {
        override fun run() {
            val w = store.loadWatch()
            if (w == null || w.phase == Watch.PHASE_DONE) { finish(); return }
            val now = System.currentTimeMillis()
            if (now - w.startedAt > MAX_MS) {
                alert(Notice("⏹ 버스 알림 자동 종료", "3시간이 지나 감시를 멈췄습니다"))
                stop(this@WatchService)
                return
            }
            try {
                val buses = Tago.buses(store.key, w.cityCode, w.routeId)
                val r = Logic.step(w, buses, now)
                // 그 사이 사용자가 중지했으면 결과를 버린다
                if (store.loadWatch() == null) { finish(); return }
                store.saveWatch(r.watch)
                store.saveStatus(r.status)
                r.notices.lastOrNull()?.let { alert(it) }
                updateOngoing(r.watch, r.status)
                if (r.watch.phase == Watch.PHASE_DONE) {
                    handler.postDelayed({ finish() }, 3_000)
                    return
                }
            } catch (e: Exception) {
                val prev = store.loadStatus() ?: Status(phase = w.phase)
                store.saveStatus(prev.copy(message = "조회 오류: ${e.message}", updatedAt = now))
            }
            handler.postDelayed(this, POLL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        createChannels()
        thread = HandlerThread("bus-watch").also { it.start() }
        handler = Handler(thread.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground("버스 감시를 시작합니다")
        val now = System.currentTimeMillis()
        when (intent?.action) {
            ACTION_START -> {
                val json = intent.getStringExtra(EXTRA_WATCH)
                if (json != null) {
                    val w = Store.watchFromJson(org.json.JSONObject(json)).copy(startedAt = now)
                    store.saveWatch(w)
                    store.saveStatus(Status(phase = w.phase, message = "감시 시작", updatedAt = now))
                }
            }
            ACTION_BOARDED -> {
                val v = intent.getStringExtra(EXTRA_VEHICLE)
                val w = store.loadWatch()
                if (v != null && w != null) {
                    store.saveWatch(w.copy(phase = Watch.PHASE_RIDING, vehicle = v, misses = 0,
                        alightNotified = false, finalNotified = false))
                }
            }
        }
        if (store.loadWatch() == null) { finish(); return START_NOT_STICKY }
        acquireWakeLock()
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        thread.quitSafely()
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    private fun finish() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "busalarm:watch").apply {
            setReferenceCounted(false)
            acquire(MAX_MS)
        }
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_WATCH, "버스 감시 중", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERT, "승하차 알림", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(false) // 진동은 앱이 직접 울림(알람 진동)
                setSound(null, null)
            }
        )
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun ongoing(text: String): Notification =
        Notification.Builder(this, CH_WATCH)
            .setSmallIcon(R.drawable.ic_stat_bus)
            .setContentTitle("버스 알림")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openApp())
            .build()

    private fun goForeground(text: String) {
        val n = ongoing(text)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(ID_ONGOING, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(ID_ONGOING, n)
        }
    }

    private fun updateOngoing(w: Watch, s: Status) {
        val text = when (w.phase) {
            Watch.PHASE_WAIT -> s.remaining?.let { "${w.routeNo}번 · 승차까지 ${it}정거장" } ?: "${w.routeNo}번 승차 대기"
            Watch.PHASE_RIDING -> s.remaining?.let { "${w.alightName}까지 ${it}정거장" } ?: "${w.alightName} 하차 대기"
            else -> "도착했습니다"
        }
        getSystemService(NotificationManager::class.java).notify(ID_ONGOING, ongoing(text))
    }

    private fun alert(n: Notice) {
        val notif = Notification.Builder(this, CH_ALERT)
            .setSmallIcon(R.drawable.ic_stat_bus)
            .setContentTitle(n.title)
            .setContentText(n.body)
            .setCategory(Notification.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(openApp())
            .build()
        getSystemService(NotificationManager::class.java).notify(ID_ALERT, notif)
        vibrate(this)
    }
}
