package ir.mafia

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

typealias M = Map<String, Any?>

class P(val id: Int, val token: String, val name: String) {
    @Volatile var role = ""
    @Volatile var alive = true
    @Volatile var seen = false
    var self = false
    var shot = false
    var armor = false
    var smith = false          // زرهِ آهنگر (در روز مقابل تروریست محافظت می‌کند)
    var slaughtered = false    // سلاخی‌شده (برگشت‌ناپذیر)
    var uses = 0
    var lastT = -1
    @Volatile var host = false
}

class Pend(val who: Set<Int>, val vf: (P) -> M, val hd: (P, M) -> Boolean) {
    val latch = CountDownLatch(1)
}

object Roles {
    val names = mapOf(
        "cit" to "شهروند ساده", "doctor" to "دکتر", "karagah" to "کارآگاه", "karagah_vije" to "پوآرو",
        "sniper" to "تیرانداز", "kalantar" to "حرفه‌ای", "black_smith" to "آهنگر", "arm" to "زره‌پوش",
        "mohafez" to "محافظ", "angel" to "فرشته نجات", "keshish" to "کشیش", "freemason" to "فراماسون",
        "constantine" to "کنستانتین", "gun_smith" to "تفنگدار", "hamshhri_kein" to "همشهری کین", "mayor" to "شهردار",
        "joker" to "جوکر", "ghatel" to "قاتل", "zoodiak" to "زودیاک", "sherlock" to "شرلوک", "jack" to "جک گنجشکه",
        "nostradamos" to "نوستراداموس", "mafia" to "مافیا ساده", "raees_mafia" to "پدرخوانده", "doctor_lecter" to "دکتر لکتر",
        "spy" to "جاسوس", "terrorist" to "تروریست", "bomber" to "بمب‌گذار", "good_man" to "گودمن", "vakil" to "وکیل",
        "matador" to "ماتادور", "blocker" to "بلاکر", "natasha" to "ناتاشا", "sharlatan" to "شارلاتان"
    )
    val mafiaTeam = setOf(
        "mafia", "raees_mafia", "doctor_lecter", "spy", "terrorist", "bomber", "good_man", "vakil",
        "matador", "blocker", "natasha", "sharlatan"
    )
    val independentTeam = setOf("joker", "ghatel", "zoodiak", "sherlock", "jack", "nostradamos")
    fun isM(r: String) = mafiaTeam.contains(r)
    fun isIndie(r: String) = independentTeam.contains(r)
    fun teamOf(r: String) = if (mafiaTeam.contains(r)) "mafia" else if (independentTeam.contains(r)) "independent" else "citizen"
}

class Sc(val n: String, val d: String, val min: Int, val max: Int, val ideal: Int, val b: (Int) -> List<String>)

private fun fill(a: MutableList<String>, n: Int): List<String> { while (a.size < n) a.add("cit"); return a }

val SC = listOf(
    Sc("کلاسیک", "ساده و سریع", 5, 9, 7) { n ->
        val a = mutableListOf<String>(); repeat(if (n >= 7) 2 else 1) { a.add("mafia") }
        a.add("doctor"); a.add("karagah"); fill(a, n)
    },
    Sc("پدرخوانده", "کارآگاه، پدرخوانده را شهروند می‌بیند؛ زره‌پوش یک شلیک را تاب می‌آورد", 8, 15, 11) { n ->
        val m = if (n <= 9) 2 else if (n <= 13) 3 else 4
        val a = mutableListOf("raees_mafia"); repeat(m - 1) { a.add("mafia") }
        a.add("doctor"); a.add("karagah"); a.add("arm"); fill(a, n)
    },
    Sc("حرفه‌ای", "همه نقش‌ها + تک‌تیرانداز", 10, 20, 20) { n ->
        val a = mutableListOf("raees_mafia"); repeat(n / 3 - 1) { a.add("mafia") }
        a.add("doctor"); a.add("karagah"); a.add("arm"); a.add("sniper"); fill(a, n)
    },
    Sc("تست", "فقط برای آزمایش: ۲ تا ۴ نفر؛ بازی تا مرگ یک طرف ادامه دارد", 2, 4, 2) { n ->
        mutableListOf("mafia", "doctor", "karagah", "sniper").take(n)
    }
)

fun comp(a: List<String>) = a.groupingBy { it }.eachCount().entries.joinToString("، ") { "${Roles.names[it.key]} ×${it.value}" }

class Engine(
    val ips: () -> List<String>,
    private val speed: Double = 1.0,
    private val dayMs: Long = 45000,
    private val nightMs: Long = 30000,
    private val voteMs: Long = 60000
) {
    private val lock = Any()
    var onChange: () -> Unit = {}
    var onReset: () -> Unit = {}
    @Volatile var phase = "lobby"
    private val pl = ArrayList<P>()
    private var saying: M? = null
    private var sn = 0
    @Volatile private var pend: Pend? = null
    @Volatile private var endsAt = 0L
    private val log = ArrayList<String>()
    private var night = 1
    @Volatile var winner: String? = null
    @Volatile private var test = false
    @Volatile private var revealRole = true
    @Volatile private var showVotes = false
    @Volatile private var docNoRepeat = true
    @Volatile private var manual = false
    @Volatile private var voice = false
    @Volatile private var twoRound = true
    @Volatile private var defense = false
    @Volatile private var paused = false
    @Volatile private var speaker = -1
    @Volatile private var pickedNext: Int? = null   // گویندهٔ فعلی نفر بعدی را خودش انتخاب میکند
    @Volatile private var turn: CountDownLatch? = null
    @Volatile private var endDay = false
    @Volatile private var speakMs = dayMs
    @Volatile var chalUsed = HashSet<Int>()
    @Volatile var chalReq: M? = null
    @Volatile var chalAnswer: String? = null
    @Volatile var chalLatch: CountDownLatch? = null
    private val chalPending = ArrayList<M>()
    private val chalDecisions = ArrayList<M>()
    private val chalCarry = HashMap<Int, Long>()
    @Volatile private var chalFreeze = false
    @Volatile private var chalFrozenRem = 0L
    @Volatile private var stopGame = false
    private var dayNo = 0
    private var speakStart = 0   // تصادفی در هر بازی: اولین گوینده همیشه یک نفر نباشد
    private var dayStartId = -1  // اولین گویندهٔ روز بعد (انتخاب غیرفعال میزبان)
    private var lastDayStarter = -1
    @Volatile private var askingStart = false // بعد از اعلام روز، منتظر پاسخ میزبان
    private var startLatch: CountDownLatch? = null
    private var pendingStarter = -1
    private val awayTokens = HashSet<String>()  // اتصال بسته شده؛ قابل بازگشت با همان نام
    @Volatile var isActive: (String) -> Boolean = { false } // توسط سرور تنظیم می‌شود
    @Volatile private var local = false
    @Volatile private var localToken: String? = null
    private val ctl = P(0, "", "گرداننده").also { it.host = true }
    @Volatile private var silenced: Int? = null
    private val queue = ArrayList<Int>()
    private val spoken = ArrayList<Int>()
    // وضعیت نقش‌های مرجع (هر بازی از نو پر می‌شود)
    private val blockedIds = HashSet<Int>()      // بلاک ماتادور/بلاکر در همین شب
    private var saveActor: Int? = null           // دکتر
    private var bgActor: Int? = null             // محافظ
    private var lecActor: Int? = null            // دکتر لکتر
    private var natActor: Int? = null            // ناتاشا
    private var shaActor: Int? = null            // شارلاتان
    private var manActor: Int? = null            // قاتل
    private var bsActor: Int? = null             // آهنگر
    private var hamActor: Int? = null            // همشهری کین
    private var vakActor: Int? = null            // وکیل
    private var bsTarget: Int? = null            // گیرندهٔ زره آهنگر این شب
    private var hamPick: Int? = null             // سوژهٔ همشهری کین
    private var hamKill = false                  // همشهری کین شب بعد بمیرد
    private var vakilClient: Int? = null         // موکل وکیل (امروز از رأی خارج است)
    private var gunTo: Int? = null               // صاحب تفنگ جنگی
    private val pracTo = HashSet<Int>()          // صاحبان تفنگ مشقی (بدون اثر)
    private var bombT: Int? = null               // صندلی بمباری‌شده
    private var bombCode = -1                    // رمز خنثی‌سازی ۱..۴
    private var keshishBonus: Int? = null        // زمان اضافهٔ صحبت برای سوژهٔ کشیش
    private var masonDeath = false               // مرگ ماسونی این شب
    private val mason = HashSet<Int>()           // اعضای جذب‌شدهٔ تیم ماسون
    private var initM = 1                        // تعداد اولیهٔ مافیا
    private var jackT: Int? = null               // شیشهٔ عمر جک
    private var hamKillT: Int? = null            // همشهری کین شب بعد بمیرد (اعلام‌شده)
    private var noSide = "c"                     // پیش‌بینی نوستراداموس: m یا c

    private val MSF = listOf(
        "mafia", "raees_mafia", "doctor_lecter", "spy", "terrorist", "bomber", "good_man", "vakil",
        "matador", "blocker", "natasha", "sharlatan"
    )
    private val CSF = listOf(
        "cit", "doctor", "karagah", "karagah_vije", "sniper", "kalantar", "black_smith", "arm", "mohafez",
        "angel", "keshish", "freemason", "constantine", "gun_smith", "hamshhri_kein", "mayor"
    )
    private val INDEP = listOf("joker", "ghatel", "zoodiak", "sherlock", "jack", "nostradamos")

    private fun cfgRoles(c: M, n: Int): List<String>? {
        val mc = (c["mafia"] as? Number)?.toInt() ?: return null
        val l = ArrayList<String>()
        for (k in MSF) if (c[k] == true) l.add(k)
        if (l.size > mc) return null
        while (l.size < mc) l.add("mafia")
        for (k in CSF) if (k != "freemason" && c[k] == true) l.add(k)
        for (k in INDEP) if (c[k] == true) l.add(k)
        // فراماسون همیشه دو نفر است (کلید «freemason» و نام قدیمی «fm» هر دو پذیرفته می‌شوند)
        if (c["freemason"] == true || c["fm"] == true) { l.add("freemason"); l.add("freemason") }
        if (mc < 1 || l.size > n || mc * 2 >= n) return null
        return fill(l, n)
    }

    private fun begin(m: M): Boolean {
        var rs: List<String>? = null
        val cfg = m["cfg"] as? Map<*, *>
        if (cfg != null) {
            @Suppress("UNCHECKED_CAST") val cm = cfg as Map<String, Any?>
            rs = cfgRoles(cm, pl.size)?.shuffled()
            revealRole = (cm["reveal"] as? Boolean) ?: true
            showVotes = (cm["votes"] as? Boolean) ?: false
            docNoRepeat = (cm["docRule"] as? Boolean) ?: true
            (cm["speak"] as? Number)?.let { speakMs = it.toLong().coerceIn(10L, 300L) * 1000 }
            test = false
        } else {
            val sc = SC.getOrNull((m["sc"] as? Number)?.toInt() ?: -1)
            if (sc != null && pl.size in sc.min..sc.max) { rs = sc.b(pl.size).shuffled(); test = sc.n == "تست"; revealRole = true; showVotes = false; docNoRepeat = true }
        }
        val roles = rs ?: return false
        blockedIds.clear(); mason.clear(); masonDeath = false
        chalUsed.clear(); chalReq = null; chalAnswer = null; chalLatch = null
        chalPending.clear(); chalDecisions.clear(); chalCarry.clear()
        pickedNext = null; speaker = -1; turn = null; endDay = false
        chalFreeze = false; chalFrozenRem = 0L
        stopGame = false
        saveActor = null; bgActor = null; lecActor = null; natActor = null; shaActor = null
        manActor = null; bsActor = null; hamActor = null; vakActor = null
        bsTarget = null; hamPick = null; hamKill = false; vakilClient = null
        gunTo = null; pracTo.clear(); bombT = null; bombCode = -1; keshishBonus = null; jackT = null
        hamKillT = null; noSide = "c"
        silenced = null
        initM = roles.count { Roles.isM(it) }
        // زره: زره‌پوش از ابتدا زره دارد؛ پدرخوانده، قاتل و زودیاک هم زره شبانه دارند
        pl.forEachIndexed { i, q ->
            q.role = roles[i]
            q.uses = 0; q.self = false; q.shot = false; q.lastT = -1; q.seen = false
            q.slaughtered = false; q.smith = false
            q.armor = roles[i] == "arm" || roles[i] == "raees_mafia" || roles[i] == "ghatel" || roles[i] == "zoodiak"
        }
        phase = "reveal"
        // نقطهٔ شروع نوبت صحبت در هر بازی تصادفی است (همیشه بازیکن ۱ نباشد)
        speakStart = if (pl.isEmpty()) 0 else kotlin.random.Random.nextInt(pl.size)
        dayStartId = -1; lastDayStarter = -1
        dayNo = 0
        Thread { run() }.start()
        return true
    }

    fun localStart(b: M): M = synchronized(lock) {
        if (phase != "lobby") return@synchronized mapOf("err" to "بازی در جریان است")
        val n = (b["n"] as? Number)?.toInt() ?: (b["names"] as? List<*>)?.size ?: 0
        if (n < 3 || n > 30) return@synchronized mapOf("err" to "تعداد بازیکن نامعتبر است")
        pl.clear()
        val given = (b["names"] as? List<*>)?.map { (it as? String ?: "").trim().take(16) } ?: emptyList()
        val used = HashSet<String>()
        for (i in 1..n) {
            var nm = given.getOrNull(i - 1)?.ifEmpty { null } ?: "بازیکن $i"
            while (!used.add(nm)) nm += "'"
            pl.add(P(i, java.util.UUID.randomUUID().toString(), nm))
        }
        manual = (b["manual"] as? Boolean) ?: false
        voice = (b["voice"] as? Boolean) ?: !manual
        twoRound = (b["twoRound"] as? Boolean) ?: true
        local = true
        val tk = java.util.UUID.randomUUID().toString()
        localToken = tk
        if (!begin(b)) { pl.clear(); local = false; localToken = null; return@synchronized mapOf("err" to "ترکیب نقش‌ها معتبر نیست") }
        push()
        mapOf("token" to tk)
    }

    private fun push() = onChange()
    private fun waitMs(ms: Long) {
        var left = (ms * speed).toLong()
        while (left > 0) { if (stopGame) return; val c = minOf(100L, left); Thread.sleep(c); if (!paused) left -= c }
    }

    private fun nap(ms: Long) {
        if (manual) return
        waitMs(ms)
    }

    private fun awaitL(latch: CountDownLatch, ms: Long) {
        if (ms <= 0) { latch.await(); return }
        var last = System.currentTimeMillis()
        while (true) {
            if (stopGame) return
            if (latch.await(100, TimeUnit.MILLISECONDS)) return
            val now = System.currentTimeMillis()
            if (chalFreeze) {
                endsAt = now + chalFrozenRem
                last = now
                continue
            }
            if (paused) endsAt += now - last else if (now >= endsAt) return
            last = now
        }
    }
    private fun p(t: String?): P? = pl.firstOrNull { it.token == t }
    private fun byId(x: Any?): P? { val i = (x as? Number)?.toInt() ?: return null; return pl.firstOrNull { it.id == i } }
    private fun alive() = pl.filter { it.alive }

    private fun scen(): List<M> {
        val n = pl.size
        return SC.withIndex().filter { n in it.value.min..it.value.max }
            .sortedBy { Math.abs(it.value.ideal - n) }
            .map { mapOf("i" to it.index, "n" to it.value.n, "d" to it.value.d, "c" to comp(it.value.b(n))) }
    }

    private fun viewLocal(): String {
        val pd = pend
        val prompts = LinkedHashMap<String, Any?>()
        if (pd != null) for (id in pd.who) { val q = if (id == 0) ctl else byId(id); if (q != null) prompts[id.toString()] = pd.vf(q) }
        return Json.write(mapOf(
            "local" to true, "voice" to voice, "manual" to manual, "defense" to defense, "phase" to phase, "say" to saying, "night" to night, "winner" to winner, "log" to log.takeLast(5),
            "chal" to chalUsed.toList(), "chalReq" to chalReq, "chalWait" to chalPending.size, "pick" to pickedNext,
            "dayStart" to dayStartId, "lastStarter" to lastDayStarter, "askStart" to askingStart,
            "rem" to (if (endsAt > 0) maxOf(0L, endsAt - System.currentTimeMillis()) else 0L), "paused" to paused, "speakSec" to speakMs / 1000,
            "sp" to (if (phase == "day" || phase == "introday") mapOf("cur" to speaker, "q" to queue.toList(), "done" to spoken.toList()) else null),
            "players" to pl.map { mapOf("id" to it.id, "name" to it.name, "alive" to it.alive, "seen" to it.seen, "role" to it.role, "rn" to Roles.names[it.role], "m" to (if (Roles.isM(it.role)) 1 else 0)) },
            "prompts" to prompts
        ))
    }

    fun view(t: String?): String = synchronized(lock) {
        if (local && t != null && t == localToken) return@synchronized viewLocal()
        val me = p(t)
        val end = phase == "end"
        val host = me?.host == true
        val hostLobby = host && phase == "lobby"
        val pd = pend
        Json.write(mapOf(
            "phase" to phase, "say" to saying, "rem" to (if (endsAt > 0) maxOf(0L, endsAt - System.currentTimeMillis()) else 0L), "paused" to paused, "speakSec" to speakMs / 1000,
            "sp" to (if (phase == "day" || phase == "introday") mapOf("cur" to speaker, "q" to queue.toList(), "done" to spoken.toList()) else null), "night" to night, "winner" to winner,
            "log" to log.takeLast(5),
            "chal" to chalUsed.toList(), "chalReq" to chalReq, "chalWait" to chalPending.size, "pick" to pickedNext,
            "dayStart" to dayStartId, "lastStarter" to lastDayStarter, "askStart" to askingStart,
            "me" to me?.let { mapOf("id" to it.id, "name" to it.name, "role" to it.role, "rn" to Roles.names[it.role], "alive" to it.alive, "host" to it.host, "m" to (if (Roles.isM(it.role)) 1 else 0)) },
            "players" to pl.map { mapOf("id" to it.id, "name" to it.name, "alive" to it.alive, "seen" to it.seen, "rn" to (if (end) Roles.names[it.role] else null)) },
            "prompt" to (if (me != null && pd != null && pd.who.contains(me.id)) pd.vf(me) else null),
            "sc" to (if (hostLobby) scen() else null),
            "urls" to (if (host) ips() else null)
        ))
    }

    fun join(b: M, loop: Boolean): M = synchronized(lock) {
        val supplied = b["token"] as? String
        var me = p(supplied)
        var recovered = false
        if (me == null) {
            val name = ((b["name"] as? String) ?: "").trim().take(16)
            if (name.isEmpty()) return@synchronized mapOf("err" to "نام نامعتبر است")
            val same = pl.firstOrNull { it.name == name }
            if (same != null) {
                // بازگشت وسط بازی: همان صندلی، همان نقش، همان توکن
                if (!awayTokens.contains(same.token) && isActive(same.token))
                    return@synchronized mapOf("err" to "این نام هم\u200cاکنون در بازی حضور دارد")
                me = same; recovered = true
            } else {
                if (phase != "lobby" || pl.size >= 20)
                    return@synchronized mapOf("err" to (if (phase != "lobby") "بازی شروع شده است" else "ظرفیت بازی پر است"))
                me = P(pl.size + 1, java.util.UUID.randomUUID().toString(), name)
                pl.add(me)
            }
        }
        if (loop || pl.none { it.host }) {
            if (loop) pl.forEach { it.host = false }
            me.host = true
        }
        awayTokens.remove(me.token)
        push()
        mapOf("token" to me.token, "recovered" to recovered)
    }

    /** وضعیت اتصال SSE را برای بازگشت ایمن بازیکن ثبت میکند. */
    fun setConnected(t: String?, on: Boolean) {
        if (t.isNullOrEmpty()) return
        synchronized(lock) { if (on) awayTokens.remove(t) else awayTokens.add(t) }
    }

    private fun armChallengeWatchdog(req: M, latch: CountDownLatch) {
        Thread {
            try { latch.await(30000, TimeUnit.MILLISECONDS) } catch (_: InterruptedException) { return@Thread }
            synchronized(lock) {
                if (chalReq === req && chalReq?.get("d") == null) {
                    chalReq = null; chalAnswer = null; chalLatch = null
                    chalPending.clear(); chalDecisions.clear()
                    chalFreeze = false; chalFrozenRem = 0L
                    push()
                }
            }
        }.start()
    }

    private fun activateChallenge(req: M) {
        val left = (req["left"] as? Number)?.toLong() ?: 1000L
        val latch = CountDownLatch(1)
        chalAnswer = null
        chalLatch = latch
        chalFreeze = true; chalFrozenRem = left
        endsAt = System.currentTimeMillis() + left
        chalReq = req
        push()
        armChallengeWatchdog(req, latch)
    }

    private fun clearChallengeResult() {
        Thread {
            try { Thread.sleep(9000) } catch (_: InterruptedException) { return@Thread }
            synchronized(lock) {
                if (chalReq?.get("d") != null) {
                    chalReq = null; chalAnswer = null; chalLatch = null
                    chalFreeze = false; chalFrozenRem = 0L
                    push()
                }
            }
        }.start()
    }

    private fun finalizeChallenges() {
        val dec = chalDecisions.toList()
        if (dec.isEmpty()) return
        // چالش فقط بعد از تمام شدن نوبت گوینده وارد صف میشود
        val ids = dec.map { (it["id"] as? Number)?.toInt() ?: -1 }.filter { it > 0 }
        queue.removeAll(ids)
        val rest = queue.toList()
        val left = (dec.first()["left"] as? Number)?.toLong() ?: 1000L
        chalCarry.clear()
        queue.clear()
        queue.addAll(ids)
        queue.addAll(rest)
        val pn = pickedNext
        if (pn != null && pn != speaker && queue.remove(pn)) {
            queue.add(if (queue.isNotEmpty() && queue[0] in ids) 1 else 0, pn)
        }
        endsAt = System.currentTimeMillis() + left
        chalPending.clear(); chalDecisions.clear()
        chalFreeze = false; chalFrozenRem = 0L
        chalReq = mapOf("id" to (ids.firstOrNull() ?: -1), "by" to (dec.first()["by"] ?: ""),
            "to" to (dec.first()["to"] ?: emptyList<Int>()), "at" to (dec.first()["at"] ?: 0L),
            "d" to "after", "left" to left, "n" to dec.size)
        clearChallengeResult()
        push()
    }

    fun act(t: String?, m: M) {
        synchronized(lock) {
            val me: P = (if (local && t != null && t == localToken) (byId(m["as"]) ?: ctl) else p(t)) ?: return
            val a = m["a"] as? String
            if (paused && a != "resume") return
            if (a == "start" && me.host && phase == "lobby" && pl.size >= 2) {
                begin(m)
            } else if (a == "pause" && me.host && phase != "lobby" && phase != "end") {
                paused = true; push()
            } else if (a == "resume" && me.host) {
                paused = false; push()
            } else if (a == "next" && (phase == "day" || phase == "introday") && (me.host || me.id == speaker)) {
                turn?.countDown()
            } else if (a == "setstart" && me.host && phase != "lobby" && phase != "end") {
                // میزبان تعیین میکند who امروز (پس از اعلام روز) یا روز بعد صحبت را آغاز کند.
                val id = (m["t"] as? Number)?.toInt()
                if (id != null && byId(id)?.alive == true) {
                    if (askingStart) {
                        pendingStarter = id
                        askingStart = false
                        startLatch?.countDown()
                        log.add("شروع صحبت امروز: " + (byId(id)?.name ?: ""))
                    } else {
                        dayStartId = id
                        log.add("شروع صحبت روز بعد: " + (byId(id)?.name ?: ""))
                    }
                    push()
                }
            } else if (a == "voice" && me.host && phase != "lobby" && phase != "end") {
                // صدای آپلودشدهٔ میزبان روی تمام دستگاهها پخش میشود.
                say(73, "پخش صدای میزبان", false)
            } else if (a == "add" && me.host && phase == "day" && endsAt > 0) {
                endsAt += 15000; push()
            } else if (a == "jump" && me.host && phase == "day") {
                val id = (m["t"] as? Number)?.toInt()
                if (id != null && queue.remove(id)) { queue.add(0, id); pickedNext = null; turn?.countDown() }
            } else if (a == "skip" && me.host && phase == "day") {
                endDay = true; pickedNext = null; turn?.countDown()
            } else if (a == "toggle" && me.host && local) {
                byId(m["t"])?.let { it.alive = !it.alive }; push()
            } else if (a == "force" && me.host && phase != "lobby") {
                chalReq = null; chalAnswer = null; chalFreeze = false; chalFrozenRem = 0L; chalLatch?.countDown()
                chalPending.clear(); chalDecisions.clear(); chalCarry.clear()
                pickedNext = null
                askingStart = false; pendingStarter = -1; startLatch?.countDown(); startLatch = null
                pend?.latch?.countDown(); turn?.countDown(); push()
            } else if ((a == "elim" || a == "revive") && me.host && phase != "lobby") {
                val target = byId(m["t"])
                if (target != null) {
                    target.alive = (a == "revive")
                    if (!target.alive && pend?.who?.contains(target.id) == true) pend?.latch?.countDown()
                    push()
                }
            } else if (a == "reset" && me.host) {
                stopGame = true
                askingStart = false; pendingStarter = -1; startLatch?.countDown(); startLatch = null
                chalLatch?.countDown(); pend?.latch?.countDown(); turn?.countDown()
                paused = false; manual = false; voice = false; defense = false; local = false; localToken = null; silenced = null; pl.clear(); log.clear(); saying = null; winner = null; night = 1; pend = null; phase = "lobby"
                chalReq = null; chalAnswer = null; chalLatch = null; chalUsed.clear()
                chalPending.clear(); chalDecisions.clear(); chalCarry.clear()
                awayTokens.clear()
                pickedNext = null; speaker = -1; turn = null; endDay = false
                dayStartId = -1; lastDayStarter = -1
                chalFreeze = false; chalFrozenRem = 0L
                onReset(); push()
            } else if (a == "chalAns" && phase == "day" && chalReq != null && chalAnswer == null &&
                chalReq!!["d"] == null && (chalReq!!["to"] as? List<*>)?.contains(me.id) == true) {
                val req = chalReq!!
                val rid = (req["id"] as? Number)?.toInt() ?: -1
                // چالش فقط بعد از پایان نوبت گوینده اجرا میشود؛ گزینهٔ «قبل از من» حذف شد
                val d = "after"
                if (rid > 0 && rid != speaker) {
                    val left = (req["left"] as? Number)?.toLong()
                        ?: maxOf(1000L, endsAt - System.currentTimeMillis())
                    chalAnswer = d
                    chalDecisions.add(mapOf("id" to rid, "by" to (req["by"] ?: ""),
                        "to" to (req["to"] ?: emptyList<Int>()), "at" to (req["at"] ?: 0L),
                        "d" to d, "left" to left))
                    chalLatch?.countDown()
                    chalPending.clear()
                    finalizeChallenges()
                    push()
                }
            } else if (a == "chal" && phase == "day" && me.alive && me.id != speaker &&
                !chalUsed.contains(me.id) && (chalReq == null || chalReq!!["d"] != null)) {
                chalUsed.add(me.id)
                val spId = speaker
                val hostId = pl.firstOrNull { it.host && it.alive }?.id ?: -1
                val targets = listOf(spId, hostId).filter { it > 0 && it != me.id }.distinct()
                val left = maxOf(1000L, endsAt - System.currentTimeMillis())
                val req = mapOf("id" to me.id, "by" to me.name, "to" to targets,
                    "at" to System.currentTimeMillis(), "left" to left)
                if (chalReq == null || chalReq!!["d"] != null) activateChallenge(req)
                else { chalPending.add(req); push() }
            } else {
                val pd = pend
                if (pd != null && pd.who.contains(me.id)) {
                    if (pd.hd(me, m)) pd.latch.countDown() else push()
                }
            }
            Unit
        }
    }

    private fun ask(who: List<Int>, vf: (P) -> M, hd: (P, M) -> Boolean, ms: Long) {
        val pd = Pend(who.toSet(), vf, hd)
        synchronized(lock) { pend = pd; endsAt = if (ms > 0) System.currentTimeMillis() + ms else 0 }
        push()
        awaitL(pd.latch, ms)
        synchronized(lock) { if (pend === pd) pend = null; endsAt = 0 }
        push()
    }

    private fun askCont(text: String) = ask(listOf(0), { _ -> mapOf("kind" to "cont", "text" to text) }, { _, _ -> true }, 0)

    private fun say(k: Int, t: String, wait: Boolean = true) {
        synchronized(lock) { saying = mapOf("k" to k, "t" to t, "n" to ++sn) }
        push()
        if (wait) { if (manual) askCont(t) else nap(1800 + t.length * 70L) }
    }

    private fun roleWake(k: Int, text: String) { say(k, text, false); waitMs(1200) }
    private fun roleSleep(k: Int, text: String) { say(k, text, false); waitMs(1200) }

    private fun wakeRole(kw: Int, ks: Int, name: String, who: List<P>, vf: (P) -> M, hd: (P, M) -> Boolean, ms: Long) {
        roleWake(kw, "$name بیدار شود.")
        if (who.isEmpty()) waitMs(6000 + (Math.random() * 3000).toLong())
        else ask(who.map { it.id }, vf, hd, if (ms <= 0L) 30000L else ms)
        say(ks, "$name بخوابد.", false)
        waitMs(5000)
    }

    // نوستراداموس: فقط وقتی می‌برد که ساید پیش‌بینی‌شده‌اش برنده شده باشد (و زنده باشد)
    private fun noSideWin(w: String): String {
        if (w != "مافیا" && w != "شهروندان") return w
        pl.firstOrNull { it.role == "nostradamos" && it.alive } ?: return w
        val pred = if (noSide == "m") "مافیا" else "شهروندان"
        return if (w == pred) "$w و نوستراداموس" else w
    }

    private fun win(): String? {
        val a = alive()
        val m = a.count { Roles.isM(it.role) }
        val c = a.size - m
        if (test) return if (m == 0) "شهروندان" else if (c == 0) "مافیا" else null
        // تا وقتی قاتل یا زودیاک زنده است: بازی با قانون «سه نفر آخر» ادامه می‌یابد
        val kz = a.any { it.role == "ghatel" || it.role == "zoodiak" }
        // ۱) تساوی با مافیا → برد مافیا (فقط وقتی قاتل/زودیاک زنده نیستند)
        if (m > 0 && m >= c && !kz) return noSideWin("مافیا")
        // ۲) مافیا تمام شد و جک زنده است → برد جک (با حضور قاتل/زودیاک ادامه بازی)
        if (m == 0 && a.any { it.role == "jack" } && !kz) return "جک"
        // ۳) سه نفر آخر: نقش‌های مستقل تنها برنده می‌شوند
        if (a.size <= 3) {
            if (a.any { it.role == "ghatel" }) return "قاتل"
            if (a.any { it.role == "zoodiak" }) return "زودیاک"
            if (a.any { it.role == "sherlock" }) {
                // شرلوک در سه نفر آخر باید «دست بدهد»؛ با مافیا یا جوکر دست بدهد به تنهایی می‌برد
                val sl = a.first { it.role == "sherlock" }
                val others = a.filter { it != sl }
                var side: Int? = null
                ask(listOf(sl.id),
                    { _ -> mapOf("kind" to "pick", "title" to "سه نفر آخر: با چه کسی دست می‌دهی؟", "skip" to 1,
                        "opts" to others.map { it.id }) },
                    { _, m2 -> val x = byId(m2["t"]); if (x != null && x.alive && x != sl) side = x.id; true },
                    voteMs)
                val sx = side?.let { byId(it) }
                if (sx != null && (Roles.isM(sx.role) || sx.role == "joker")) return "شرلوک"
                // دست ندادن درست → بررسی جک ادامه می‌یابد
            }
            if (a.any { it.role == "jack" }) return "جک"
        }
        // ۴) مافیا تمام شد و مستقلی باقی نمانده → برد شهروندان (دلقک فقط با رأی خارج می‌شود)
        if (m == 0 && a.none { it.role in INDEP }) return noSideWin("شهروندان")
        return null
    }

    private fun finish(w: String) { synchronized(lock) { winner = w; phase = "end" }; push() }

    private fun reveal() {
        phase = "reveal"
        ask(pl.map { it.id }, { q -> if (q.seen) mapOf("kind" to "wait") else mapOf("kind" to "reveal") },
            { q, _ -> q.seen = true; pl.all { it.seen } }, 0)
    }

    // ???? ???????: ?? ???? ?? ?????? ?? ?????? ??????? -> ?????? ?????? ?? ??? ???? (30 ????) -> ?? ???????
    private fun introDay() {
        phase = "introday"; push()
        val all = pl.map { it.id }
        val ids = if (all.isEmpty()) all else all.drop(speakStart % all.size) + all.take(speakStart % all.size)
        synchronized(lock) { queue.clear(); queue.addAll(ids); spoken.clear(); pickedNext = null; endDay = false }
        while (true) {
            if (stopGame) return
            val pid = synchronized(lock) {
                if (endDay || queue.isEmpty()) null else queue.removeAt(0)
            } ?: break
            val q = byId(pid) ?: break
            synchronized(lock) { speaker = pid; turn = CountDownLatch(1); endsAt = System.currentTimeMillis() + 30000L; pickedNext = null }
            push()
            awaitL(turn!!, 30000L)
            synchronized(lock) { spoken.add(pid) }
        }
        synchronized(lock) { speaker = -1; endsAt = 0; phase = "intro"; pickedNext = null }
    }

    private fun intro() {
        phase = "intro"
        say(2, "شب معارفه. همه چشم‌های خود را ببندند.")
        nap(1200)
        val mf = pl.filter { Roles.isM(it.role) }
        val ack = HashSet<Int>()
        wakeRole(8, 9, "مافیا", mf,
            { _ -> mapOf("kind" to "team", "team" to mf.map { listOf(it.name, Roles.names[it.role]) }) },
            { q, _ -> ack.add(q.id); ack.size >= (if (local) 1 else mf.size) }, 0)
        val fms = pl.filter { it.role == "freemason" }
        if (fms.isNotEmpty()) {
            val ack2 = HashSet<Int>()
            wakeRole(64, 65, "فراماسون", fms, { _ -> mapOf("kind" to "team", "team" to fms.map { listOf(it.name, "فراماسون") }) },
                { q, _ -> ack2.add(q.id); ack2.size >= (if (local) 1 else fms.size) }, 0)
        }
        // نوستراداموس: سه بازیکن را نشان می‌دهد، تعداد مافیا را می‌گیرد و سایدش را پیش‌بینی می‌کند
        for (n in pl.filter { it.role == "nostradamos" }) {
            roleWake(30, "نوستراداموس بیدار شود.")
            val picks = ArrayList<Int>()
            repeat(3) {
                var p: Int? = null
                ask(listOf(n.id),
                    { _ -> mapOf("kind" to "pick", "title" to "یکی از بازیکنان را انتخاب کن (${picks.size + 1}/3)",
                        "opts" to alive().filter { !picks.contains(it.id) }.map { it.id }) },
                    { _, m -> val x = byId(m["t"]); if (x != null && x.alive && !picks.contains(x.id)) { p = x.id; picks.add(x.id) }; true },
                    nightMs)
                if (p == null) { alive().firstOrNull { !picks.contains(it.id) }?.let { picks.add(it.id) } }
            }
            val mc = picks.count { id -> byId(id)?.let { Roles.isM(it.role) } == true }
            ask(listOf(n.id), { _ -> mapOf("kind" to "info", "text" to "تعداد مافیا بین سه نفر: $mc") }, { _, _ -> true }, nightMs)
            if (mc >= 2) {
                noSide = "m"
                ask(listOf(n.id), { _ -> mapOf("kind" to "info", "text" to "با توجه به تعداد مافیا، باید با ساید مافیا وارد بازی شوی.") }, { _, _ -> true }, nightMs)
            } else {
                var s = ""
                ask(listOf(n.id),
                    { _ -> mapOf("kind" to "pick", "title" to "کدام تیم برنده می‌شود؟", "opts" to listOf("شهروندان", "مافیا")) },
                    { _, m -> s = (m["t"] as? String) ?: ""; true },
                    nightMs)
                noSide = if (s == "مافیا") "m" else "c"
            }
            synchronized(lock) { log.add("نوستراداموس ساید ${if (noSide == "m") "مافیا" else "شهروندان"} را پیش‌بینی کرد.") }
            roleSleep(31, "نوستراداموس بخوابد.")
        }
        for ((r, kw, ks) in listOf(Triple("doctor", 10, 11), Triple("karagah", 12, 13), Triple("sniper", 14, 15), Triple("kalantar", 16, 17), Triple("arm", 18, 19), Triple("mohafez", 20, 21), Triple("angel", 22, 23), Triple("keshish", 24, 25), Triple("gun_smith", 26, 27), Triple("hamshhri_kein", 28, 29))) {
            val h = pl.filter { it.role == r }
            if (h.isNotEmpty()) wakeRole(kw, ks, Roles.names[r] ?: r, h, { _ -> mapOf("kind" to "know") }, { _, _ -> true }, 0)
        }
    }

    // استعلام کارآگاه: مافیا مثبت (به‌جز پدرخوانده که منفی است)، جاسوس مثبت؛
    // شارلاتان نتیجهٔ استعلام هدفش را برعکس می‌کند.
    private fun looksMafia(x: P, charl: Map<Int, Boolean>): Boolean {
        return charl[x.id] ?: (Roles.isM(x.role) && x.role != "raees_mafia")
    }

    private fun night() {
        phase = "night"; push()
        say(1, "شب شد. همه چشم‌های خود را ببندند.")
        nap(1500)
        // پاک‌سازی وضعیت یک‌شبه
        blockedIds.clear(); saveActor = null; bgActor = null; lecActor = null
        natActor = null; shaActor = null; manActor = null; bsActor = null
        hamActor = null; vakActor = null; bsTarget = null; hamPick = null
        masonDeath = false; vakilClient = null
        val dawn = ArrayList<String>()          // پیام‌های اعلام‌شده در صبح
        var save: Int? = null
        var sniperT = -1
        var sniperA: Int? = null
        var kalBy = -1
        var kalT = -1
        var bgT: Int? = null
        var lecSave: Int? = null
        var zooT: Int? = null
        var zooBy = -1
        var zooReflect = false                  // زودیاک به زره‌پوش/محافظ زد → خودش می‌میرد
        val charl = HashMap<Int, Boolean>()     // شارلاتان: نتیجهٔ استعلام هدف را برعکس می‌کند
        val visits = HashMap<Int, MutableList<Int>>()
        fun visit(a: P, t: P) { visits.getOrPut(t.id) { ArrayList() }.add(a.id) }

        // ---- شرلوک: پیش از مافیا بیدار می‌شود و نقش یک بازیکن را حدس می‌زند ----
        for (sl in pl.filter { it.role == "sherlock" && it.alive }) {
            roleWake(32, "شرلوک بیدار شود.")
            var st: Int? = null
            var guess: String? = null
            ask(listOf(sl.id),
                { _ -> mapOf("kind" to "pick", "title" to "نقش چه کسی را حدس می‌زنی؟", "skip" to 1,
                    "opts" to alive().filter { it != sl }.map { it.id }) },
                { _, m -> val x = byId(m["t"]); if (x != null && x.alive && x != sl) { st = x.id; sl.uses = 1 }; true },
                nightMs)
            if (st != null) {
                val opts = alive().mapNotNull { Roles.names[it.role] }.distinct()
                ask(listOf(sl.id),
                    { _ -> mapOf("kind" to "pick", "title" to "نقش او چیست؟", "skip" to 1, "opts" to opts) },
                    { _, m -> guess = m["t"] as? String; true },
                    nightMs)
                val tg = byId(st)
                val g = guess
                if (tg != null && tg.alive && g != null && g == Roles.names[tg.role]) {
                    // حدس درست: شرلوک نقش او را می‌گیرد و او سلاخی می‌شود (برگشت‌ناپذیر)
                    val old = tg.role
                    sl.role = old
                    tg.alive = false
                    tg.slaughtered = true
                    dawn.add("${tg.name} سلاخی شد.")
                }
            }
            roleSleep(33, "شرلوک بخوابد.")
        }

        val mf = alive().filter { Roles.isM(it.role) }
        var converted = false
        // ---- گودمن: به‌جای شات، یک شهروند ساده را یک‌بار به مافیا تبدیل می‌کند ----
        // کتاب: انتخاب غلط = ضربدر؛ تبدیلی رخ نمی‌دهد و شلیک مافیا فقط در همان شب می‌سوزد؛
        // جریمه فقط همان شب است و شب‌های بعد (با شرایط) دوباره می‌تواند امتحان کند
        val gm = mf.firstOrNull { it.role == "good_man" }
        if (gm != null && gm.uses == 0 && (mf.size < initM || mf.size == 1)) {
            val cands = alive().filter { !Roles.isM(it.role) }
            if (cands.isNotEmpty()) {
                roleWake(34, "گودمن بیدار شود.")
                var pick: Int? = null
                ask(listOf(gm.id),
                    { _ -> mapOf("kind" to "pick", "title" to "یک بازیکن را برای خریداری انتخاب کن (فقط شهروند ساده تبدیل می‌شود)",
                        "skip" to 1, "opts" to cands.map { it.id }) },
                    { _, m -> val x = byId(m["t"]); if (x != null && x.alive && !Roles.isM(x.role)) pick = x.id; true },
                    nightMs)
                val p = pick
                val px = p?.let { byId(it) }
                if (px != null && px.role == "cit") {
                    px.role = "mafia"
                    gm.uses = 1
                    converted = true
                    ask(listOf(px.id),
                        { _ -> mapOf("kind" to "team", "team" to alive().filter { Roles.isM(it.role) }.map { listOf(it.name, Roles.names[it.role] ?: "") }) },
                        { _, _ -> true }, nightMs)
                } else if (px != null) {
                    // ضربدر: تبدیلی رخ نمی‌دهد و شلیک مافیا فقط همان شب می‌سوزد (بدون محرومیت دائمی)
                    converted = true
                    ask(listOf(gm.id),
                        { _ -> mapOf("kind" to "info", "text" to "ضربدر: انتخاب درست نبود. قابلیت خریداری از بین رفت و امشب شلیکی در کار نیست.") },
                        { _, _ -> true }, nightMs)
                    ask(listOf(px.id),
                        { _ -> mapOf("kind" to "info", "text" to "گرداننده به تو علامت ضربدر نشان داد؛ انتخاب درستی نبود.") },
                        { _, _ -> true }, nightMs)
                }
                roleSleep(35, "گودمن بخوابد.")
            }
        }

        val votes = LinkedHashMap<Int, Int>()
        var tgt: Int? = null
        var sixth = false
        if (!converted) {
            val raeps = mf.firstOrNull { it.role == "raees_mafia" }
            val sixthOk = { q: P -> q.role == "raees_mafia" || (local && raeps != null) }
            wakeRole(8, 9, "مافیا", mf,
                { q -> mapOf("kind" to "pick", "title" to "قربانی مافیا را انتخاب کنید",
                    "opts" to alive().filter { !Roles.isM(it.role) }.map { it.id },
                    "sixth" to sixthOk(q),
                    "votes" to votes.entries.map { listOf(byId(it.key)?.name, byId(it.value)?.name ?: "🎲 حس ششم") }) },
                { q, m -> if ((m["t"] as? String) == "sixth" && sixthOk(q)) { sixth = true; votes[q.id] = -2 } else {
                        val x = byId(m["t"]); if (x != null && x.alive && !Roles.isM(x.role)) { votes[q.id] = x.id; visit(q, x) }
                    }
                    sixth || votes.size >= (if (local) 1 else mf.size) }, nightMs)
            if (sixth && raeps != null) {
                // حس ششم پدرخوانده (کتاب): به جای شلیک، نقش یک بازیکن را حدس می‌زند؛ در صورت درستی سلاخی می‌شود
                var st: Int? = null
                ask(listOf(raeps.id),
                    { q -> mapOf("kind" to "pick", "title" to "حس ششم: نقش چه کسی را حدس می‌زنی؟", "skip" to 1, "opts" to alive().filter { it != q }.map { it.id }) },
                    { q, m -> val x = byId(m["t"]); if (x != null && x.alive && x != q) st = x.id; true },
                    nightMs)
                val stx = st
                if (stx != null) {
                    var guess: String? = null
                    val opts = alive().mapNotNull { Roles.names[it.role] }.distinct()
                    ask(listOf(raeps.id),
                        { _ -> mapOf("kind" to "pick", "title" to "نقش او چیست؟", "skip" to 1, "opts" to opts) },
                        { _, m -> guess = m["t"] as? String; true },
                        nightMs)
                    val tg = byId(stx); val g2 = guess
                    if (tg != null && tg.alive && g2 != null && g2 == Roles.names[tg.role]) {
                        tg.alive = false; tg.slaughtered = true
                        dawn.add("${tg.name} سلاخی شد.")
                    }
                }
            } else {
                val cnt = votes.values.filter { it >= 0 }.groupingBy { it }.eachCount()
                tgt = if (raeps != null && votes[raeps.id] != null && votes[raeps.id]!! >= 0) votes[raeps.id]
                else {
                    // پدرخوانده رأی نهایی ندارد (مرده یا رأی نداده): به ترتیب اولویت کتاب
                    val prio = listOf("blocker", "matador", "sharlatan", "natasha", "terrorist", "doctor_lecter", "mafia", "spy", "good_man")
                    var pick: Int? = null
                    for (r in prio) { val v = votes.entries.firstOrNull { it.value >= 0 && byId(it.key)?.role == r }; if (v != null) { pick = v.value; break } }
                    pick ?: cnt.maxByOrNull { it.value }?.key
                }
            }
        }

        fun solo(role: String, name: String, kw: Int, ks: Int, vf: (P) -> M, hd: (P, M) -> Boolean) {
            val all = pl.filter { it.role == role }
            if (all.isNotEmpty()) wakeRole(kw, ks, name, all.filter { it.alive }, vf, hd, nightMs)
        }
        fun pk(title: String, opts: List<Int>): M = mapOf("kind" to "pick", "title" to title, "opts" to opts)
        fun inf(text: String): M = mapOf("kind" to "info", "text" to text)
        fun mafiaIds() = alive().filter { Roles.isM(it.role) }.map { it.id }

        solo("matador", "ماتادور", 42, 43, { q -> pk("چه کسی را امشب بی‌اثر کنی؟", alive().filter { it != q && !Roles.isM(it.role) && it.id != q.lastT }.map { it.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x.alive && x != q && !Roles.isM(x.role) && x.id != q.lastT && q.id !in blockedIds) { blockedIds.add(x.id); q.lastT = x.id; visit(q, x) }; true })
        solo("natasha", "ناتاشا", 44, 45, { q -> pk("چه کسی فردا ساکت باشد؟", alive().filter { it != q }.map { it.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x.alive && x != q) { silenced = x.id; natActor = q.id; visit(q, x) }; true })
        solo("sharlatan", "شارلاتان", 46, 47, { q -> if (q.uses >= 2) inf("دو بار از توانایی‌ات استفاده کرده‌ای.") else pk("استعلام چه کسی برعکس شود؟", alive().filter { it != q }.map { it.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x.alive && x != q && q.uses < 2) {
                // پدرخوانده همیشه منفی است؛ انتخاب شارلاتان روی او بی‌اثر است (فرصتش سوخت)
                if (x.role != "raees_mafia") charl[x.id] = !looksMafia(x, charl)
                shaActor = q.id; q.uses++; visit(q, x) }; true })
        solo("vakil", "وکیل", 48, 49, { q -> pk("موکلت را برای امروز انتخاب کن", alive().filter { it != q }.map { it.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x.alive && x != q) { vakilClient = x.id; vakActor = q.id; visit(q, x) }; true })
        solo("doctor_lecter", "دکتر لکتر", 50, 51, { q -> pk("کدام مافیا را نجات می‌دهی؟", mafiaIds().filter { !q.self || it != q.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x.alive && Roles.isM(x.role) && (!q.self || x != q)) { lecSave = x.id; lecActor = q.id; if (x == q) q.self = true; visit(q, x) }; true })

        solo("doctor", "دکتر", 10, 11, { q -> pk("چه کسی را نجات می‌دهی؟", alive().filter { (!q.self || it != q) && !(docNoRepeat && it.id == q.lastT) }.map { it.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x.alive && (!q.self || x != q) && !(docNoRepeat && x.id == q.lastT)) { save = x.id; saveActor = q.id; if (x == q) q.self = true; q.lastT = x.id; visit(q, x) }; true })
        solo("mohafez", "محافظ", 20, 21, { q -> pk("چه کسی را شبانه سپر کنی؟", alive().filter { it != q }.map { it.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x.alive && x != q) { bgT = x.id; bgActor = q.id; visit(q, x) }; true })

        // کارآگاه: هدف را انتخاب می‌کند؛ نتیجه پس از بیدارشدن بلاکر و کشیش داده می‌شود
        var karT: Int? = null
        var karA: Int? = null
        solo("karagah", "کارآگاه", 12, 13,
            { q -> pk("از چه کسی استعلام می‌گیری؟", alive().filter { it != q }.map { it.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x.alive && x != q) { karT = x.id; karA = q.id; visit(q, x) }; true })

        // پوآرو: فقط نقش‌های مستقل را شناسایی می‌کند
        for (pv in pl.filter { it.role == "karagah_vije" && it.alive }) {
            roleWake(36, "پوآرو بیدار شود.")
            var pt: Int? = null
            ask(listOf(pv.id),
                { _ -> pk("از چه کسی استعلام مستقل بگیری؟", alive().filter { it != pv }.map { it.id }) },
                { _, m -> val x = byId(m["t"]); if (x != null && x.alive && x != pv && pv.id !in blockedIds) { pt = x.id; visit(pv, x) }; true },
                nightMs)
            val px = pt?.let { byId(it) }
            if (px != null && pv.alive) {
                val ans = if (px.role in INDEP) "نقش ${px.name}: ${Roles.names[px.role]}" else "${px.name} مستقل نیست."
                ask(listOf(pv.id), { _ -> inf(ans) }, { _, _ -> true }, nightMs)
            }
            roleSleep(37, "پوآرو بخوابد.")
        }

        solo("sniper", "تیرانداز", 14, 15,
            { q -> if (q.shot) inf("تیرت را قبلاً زده‌ای.") else mapOf("kind" to "pick", "title" to "شلیک می‌کنی؟", "skip" to 1, "sk" to "شلیک نمی‌کنم", "opts" to alive().filter { it != q }.map { it.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x != q && !q.shot) { q.shot = true; sniperT = x.id; sniperA = q.id; visit(q, x) }; true })
        solo("kalantar", "حرفه‌ای", 16, 17, { q -> pk("چه کسی را شلیک می‌کنی؟", alive().filter { it != q }.map { it.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x.alive && x != q) { kalBy = q.id; kalT = x.id; visit(q, x); q.uses++ }; true })
        solo("blocker", "بلاکر", 52, 53, { q -> pk("چه کسی را امشب بی‌اثر کنی؟", alive().filter { it != q && !Roles.isM(it.role) }.map { it.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x.alive && x != q && !Roles.isM(x.role)) { blockedIds.add(x.id); visit(q, x) }; true })

        // کشیش: اثر بلاک ماتادور/بلاکر و لالی ناتاشا را از سوژه برمی‌دارد
        solo("keshish", "کشیش", 24, 25, { q -> pk("چه کسی را پاک‌سازی کنی؟", alive().filter { it != q }.map { it.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x.alive && x != q && q.id !in blockedIds) {
                val wasB = blockedIds.remove(x.id)
                val wasS = silenced == x.id
                if (wasS) silenced = null else if (!wasB) keshishBonus = x.id
                visit(q, x)
            }; true })

        // نتیجهٔ استعلام کارآگاه — پس از بلاکر و کشیش (اگر بلاک شده باشد همیشه «منفی»)
        val karTarget = karT
        val karActor = karA
        if (karTarget != null && karActor != null) {
            val kv = byId(karTarget)
            val ka = byId(karActor)
            if (kv != null && ka != null && ka.alive) {
                if (shaActor != null && shaActor in blockedIds) charl.clear()
                val ans = if (karActor in blockedIds) false else looksMafia(kv, charl)
                ask(listOf(karActor),
                    { _ -> mapOf("kind" to "result", "name" to kv.name, "m" to ans) },
                    { _, _ -> true }, nightMs)
            }
        }

        var manT: Int? = null
        solo("ghatel", "قاتل", 54, 55, { q -> pk("چه کسی را می‌کشی؟", alive().filter { it != q }.map { it.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x.alive && x != q && q.id !in blockedIds) { manT = x.id; manActor = q.id; visit(q, x) }; true })
        // جک: هر شب شیشهٔ عمر (طلسم) خود را مشخص می‌کند؛ فقط با مرگ او از بازی می‌رود
        solo("jack", "جک گنجشکه", 56, 57, { q -> pk("شیشهٔ عمرت را روی چه کسی بگذاری؟", alive().filter { it != q }.map { it.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x.alive && x != q && q.id !in blockedIds) { jackT = x.id; visit(q, x) }; true })
        // زودیاک: فقط در شب‌های زوج شلیک می‌کند؛ به زره‌پوش یا محافظ زند → خودش می‌میرد
        if (night % 2 == 0) solo("zoodiak", "زودیاک", 58, 59,
            { q -> pk("به چه کسی شلیک می‌کنی؟", alive().filter { it != q }.map { it.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x.alive && x != q && q.id !in blockedIds) {
                zooBy = q.id
                if (x.role == "arm" || x.role == "mohafez") zooReflect = true
                else if (x.id != bgT) { zooT = x.id; visit(q, x) }
            }; true })
        solo("black_smith", "آهنگر", 60, 61, { q -> pk("به چه کسی زره بدهی؟", alive().filter { it != q }.map { it.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x.alive && x != q && q.id !in blockedIds) { bsTarget = x.id; bsActor = q.id; visit(q, x) }; true })
        solo("constantine", "کنستانتین", 62, 63,
            { q -> if (q.uses >= 1) inf("یک‌بار مصرف کرده‌ای.") else { val d = pl.filter { !it.alive && !it.slaughtered && it.id != q.id }
                if (d.isEmpty()) inf("کسی برای بازگشت نیست.") else pk("چه کسی را به بازی برگردانی؟", d.map { it.id }) } },
            { q, m -> val x = byId(m["t"]); if (x != null && !x.alive && !x.slaughtered && q.uses == 0 && q.id !in blockedIds) {
                x.alive = true; x.armor = false; x.smith = false; q.uses = 1
                dawn.add("${x.name} به بازی بازگشت.") }; true })
        // فراماسون: هر شب یک بازیکن را جذب تیم ماسون می‌کند؛ انتخاب مافیا (به‌جز جاسوس) = مرگ ماسونی
        // کتاب: در شب‌های بعدی تیم ماسون با هم بیدار می‌شوند و با مشورت عضو جدید اضافه می‌کنند
        if (mason.isNotEmpty() && pl.any { it.role == "freemason" && it.alive }) {
            val team = pl.filter { it.alive && (it.role == "freemason" || mason.contains(it.id)) }
            if (team.size > 1) {
                roleWake(64, "فراماسون‌ها بیدار شوند.")
                ask(team.map { it.id },
                    { _ -> mapOf("kind" to "team", "team" to team.map { listOf(it.name, if (it.role == "freemason") "فراماسون" else (Roles.names[it.role] ?: "")) }) },
                    { _, _ -> true }, nightMs)
                nap(1200)
            }
        }
        val joined = ArrayList<Int>()
        solo("freemason", "فراماسون", 64, 65,
            { q -> if (q.id in blockedIds) inf("بلاک شده‌ای و نمی‌توانی کسی را انتخاب کنی.")
                   else pk("چه کسی را به تیم ماسون اضافه کنی؟", alive().filter { it != q && it.role != "freemason" && !mason.contains(it.id) }.map { it.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x.alive && x != q && q.id !in blockedIds && x.role != "freemason" && !mason.contains(x.id)) {
                if (Roles.isM(x.role) && x.role != "spy") masonDeath = true
                else { mason.add(x.id); joined.add(x.id) }
                visit(q, x)
            }; true })
        for (jid in joined) {
            ask(listOf(jid),
                { _ -> mapOf("kind" to "team", "team" to pl.filter { it.alive && (it.role == "freemason" || mason.contains(it.id)) }
                    .map { listOf(it.name, if (it.role == "freemason") "فراماسون" else (Roles.names[it.role] ?: "")) }) },
                { _, _ -> true }, nightMs)
        }
        solo("hamshhri_kein", "همشهری کین", 28, 29,
            { q -> if (q.uses >= 1) inf("این توانایی را یک‌بار مصرف کرده‌ای.")
                   else pk("کدام بازیکن را تحقیق کنی؟", alive().filter { it != q }.map { it.id }) },
            { q, m -> val x = byId(m["t"]); if (x != null && x.alive && x != q && q.uses == 0 && q.id !in blockedIds) { hamPick = x.id; hamActor = q.id; visit(q, x) }; true })

        // تفنگدار: هر شب حداکثر دو تفنگ (کتاب عدد دقیق برای شب نمی‌دهد؛ از تصمیم کاربر: ۲)؛
        // نمی‌تواند به خودش بدهد؛ مشقی فقط تا وقتی تفنگ جنگی در اختیار است؛
        // نوع تفنگ را گیرنده نمی‌داند و بعد از شلیک اعلام می‌شود
        val gsm = pl.firstOrNull { it.role == "gun_smith" && it.alive }
        if (gsm != null) {
            roleWake(26, "تفنگدار بیدار شود.")
            if (gsm.id in blockedIds) {
                if (gsm.uses == 0) { gsm.uses = 1; synchronized(lock) { log.add("تفنگ جنگی به تفنگدار برگشت و سوخت؛ فرصت از دست رفت.") } }
                ask(listOf(gsm.id), { _ -> inf("بلاک شده‌ای؛ نمی‌توانی تفنگ بدهی.") }, { _, _ -> true }, nightMs)
            } else if (gsm.uses >= 1) {
                ask(listOf(gsm.id), { _ -> inf("تفنگ جنگی‌ات را سوزانده‌ای و دیگر فرصتی نداری.") }, { _, _ -> true }, nightMs)
            } else {
                var given = 0
                while (given < 2) {
                    val cands = alive().filter { it != gsm }
                    if (cands.isEmpty()) break
                    var pick: Int? = null
                    ask(listOf(gsm.id),
                        { _ -> mapOf("kind" to "pick", "title" to "تفنگ را به چه کسی بدهی؟ (${given + 1}/2)", "skip" to 1, "opts" to cands.map { it.id }) },
                        { _, m -> val x = byId(m["t"]); if (x != null && x.alive && x != gsm) pick = x.id; true },
                        nightMs)
                    val px = pick ?: break
                    val topts = ArrayList<String>()
                    if (gunTo == null) topts.add("تفنگ جنگی")
                    topts.add("تفنگ مشقی")
                    var tsel: String? = null
                    ask(listOf(gsm.id),
                        { _ -> mapOf("kind" to "pick", "title" to "نوع تفنگ؟", "opts" to topts) },
                        { _, m -> tsel = m["t"] as? String; true },
                        nightMs)
                    when (tsel) {
                        "تفنگ جنگی" -> if (gunTo == null) { gunTo = px; visit(gsm, byId(px)!!) }
                        "تفنگ مشقی" -> { pracTo.add(px); visit(gsm, byId(px)!!) }
                        else -> break
                    }
                    given++
                }
            }
            roleSleep(27, "تفنگدار بخوابد.")
        }

        // بمب‌گذار: یک‌بار صندلی بازیکنی را بمب می‌گذارد و رمز خنثی‌سازی را تعیین می‌کند
        for (b in pl.filter { it.role == "bomber" && it.alive && it.uses == 0 && it.id !in blockedIds && bombT == null }) {
            roleWake(38, "بمب‌گذار بیدار شود.")
            var bt: Int? = null
            ask(listOf(b.id),
                { _ -> mapOf("kind" to "pick", "title" to "صندلی چه کسی بمب بگذاری؟", "skip" to 1, "opts" to alive().filter { it != b }.map { it.id }) },
                { _, m -> val x = byId(m["t"]); if (x != null && x.alive && x != b) bt = x.id; true },
                nightMs)
            val t = bt
            if (t != null) {
                var code = ""
                ask(listOf(b.id),
                    { _ -> mapOf("kind" to "pick", "title" to "رمز خنثی‌سازی (۱ تا ۴)", "opts" to listOf("1", "2", "3", "4")) },
                    { _, m -> code = (m["t"] as? String) ?: ""; true },
                    nightMs)
                val c = code.toIntOrNull()
                if (c != null && c in 1..4) { bombT = t; bombCode = c; b.uses = 1 }
            }
            roleSleep(39, "بمب‌گذار بخوابد.")
        }

        val dead = ArrayList<P>()
        var jokerOut = false                 // جوکر این شب با شلیک از بازی رفت
        fun hit(x: P, saved: Boolean): Boolean { // آیا در این حمله می‌میرد؟ (زره اول می‌شود)
            if (x.armor) { if (x.role != "arm") x.armor = false; return false }
            return !saved
        }
        fun kill(x: P) {
            if (!x.alive || dead.contains(x)) return
            if (x.role == "joker") jokerOut = true
            dead.add(x)
        }
        // بلاک در پایان شب (پس از کشیش) اعمال می‌شود
        fun blockedA(a: Int?) = a != null && a in blockedIds
        val effSave = if (blockedA(saveActor)) null else save
        val effLec = if (blockedA(lecActor)) null else lecSave
        val effBg = if (blockedA(bgActor)) null else bgT
        if (blockedA(natActor)) silenced = null
        if (blockedA(vakActor)) vakilClient = null
        fun saved(x: P) = x.id == effSave || x.id == effLec
        // زره آهنگر: پیش از محاسبهٔ مرگ‌ها (زره آهنگر در تمام حالات اولویت دارد)
        val bst = bsTarget; val bsa = bsActor
        if (bst != null && bsa != null && !blockedA(bsa)) {
            val x = byId(bst)
            if (x != null && x.alive && !x.armor) { x.armor = true; x.smith = true }
        }
        // شات مافیا (محافظ در برابر شات مافیا فدا می‌شود)
        if (tgt != null) {
            val x = byId(tgt)!!
            val b = pl.firstOrNull { it.role == "mohafez" && it.alive }
            if (b != null && effBg == tgt && b != x) kill(b)
            else if (hit(x, saved(x))) kill(x)
        }
        // تیرانداز: هدف می‌میرد مگر زره یا درمان (بدون عکس‌العمل تیر)
        if (sniperT >= 0 && !blockedA(sniperA)) { val x = byId(sniperT)!!; if (hit(x, saved(x))) kill(x) }
        // حرفه‌ای: مافیا/مستقل → هدف می‌میرد؛ شهروند → خود حرفه‌ای حتی با زره و درمان
        if (kalT >= 0 && !blockedA(kalBy)) {
            val x = byId(kalT)!!
            if (Roles.isM(x.role) || x.role in INDEP) { if (hit(x, saved(x))) kill(x) }
            else { val kh = byId(kalBy)!!; kill(kh) }
        }
        // قاتل
        val mt = manT
        if (mt != null) { val x = byId(mt)!!; if (hit(x, saved(x))) kill(x) }
        // زودیاک (شب‌های زوج)
        val zt = zooT
        if (zt != null) { val x = byId(zt)!!; if (hit(x, saved(x))) kill(x) }
        // نامیرایی شب: جک، نوستراداموس و شرلوکِ بدون عملیات (تا روز سوم) از شلیک شبانه جان سالم به در می‌برند
        dead.removeAll { it.role == "jack" || it.role == "nostradamos" || (it.role == "sherlock" && it.uses == 0 && dayNo < 3) }
        dead.forEach { it.alive = false }
        // طلسم جک: با مرگ صاحب شیشهٔ عمر، جک هم از بازی می‌رود
        val jt = jackT
        if (jt != null) {
            val tx = byId(jt)
            val jk = pl.firstOrNull { it.role == "jack" && it.alive }
            if (tx != null && !tx.alive && jk != null) {
                jk.alive = false
                dawn.add("${jk.name} با از دست رفتن شیشهٔ عمرش از بازی رفت.")
            }
        }
        // فرشتهٔ نجات: یک‌بار در کل بازی، یکی از کشته‌های همین شب (به‌جز مرگ حرفه‌ای) را برمی‌گرداند
        val ang = pl.firstOrNull { it.role == "angel" && it.alive && it.uses == 0 }
        if (ang != null) {
            val cands = dead.filter { it != ang && it.id != kalBy }
            if (cands.isNotEmpty()) {
                roleWake(22, "فرشتهٔ نجات بیدار شود.")
                var ap: Int? = null
                ask(listOf(ang.id),
                    { _ -> mapOf("kind" to "pick", "title" to "کدامیک از کشته‌های امشب را برگردانی؟", "skip" to 1, "opts" to cands.map { it.id }) },
                    { _, m -> val x = byId(m["t"]); if (x != null && x in cands) ap = x.id; true },
                    nightMs)
                val p = ap
                if (p != null) {
                    val x = byId(p)!!
                    dead.remove(x); x.alive = true; ang.uses = 1
                    dawn.add("${x.name} توسط فرشتهٔ نجات زنده شد.")
                }
                roleSleep(23, "فرشتهٔ نجات بخوابد.")
            }
        }
        // مرگ اعلام‌شدهٔ همشهری کین (شب بعد، بدون نجات)
        val hk = hamKillT; hamKillT = null
        if (hk != null) {
            val x = byId(hk)
            if (x != null && x.alive) { x.alive = false; dawn.add("${x.name} به دلیل تحقیق همشهری کین کشته شد.") }
        }
        // مرگ ماسونی: فراماسون و همهٔ اعضای ماسون (به‌جز جاسوس) می‌میرند؛ زره و دکتر و فرشته بی‌اثر
        if (masonDeath) {
            val vs = pl.filter { it.alive && (it.role == "freemason" || (mason.contains(it.id) && it.role != "spy")) }
            if (vs.isNotEmpty()) {
                vs.forEach { it.alive = false }
                dawn.add("مرگ ماسونی: " + vs.joinToString(" و ") { it.name })
            }
        }
        // زودیاک به زره‌پوش یا محافظ زد → خودش حتی با درمان می‌میرد
        if (zooReflect) {
            val z = byId(zooBy)
            if (z != null && z.alive) { z.alive = false; dawn.add("${z.name} با شلیک به زره‌پوش یا محافظ کشته شد.") }
        }
        // همشهری کین: اعلام ساید سوژه در صبح و مرگ خودش در شب بعد
        val hp = hamPick; val ha = hamActor
        if (hp != null && ha != null) {
            val hx = byId(hp); val hh = byId(ha)
            if (hx != null && hx.alive && hh != null && hh.alive) {
                if (Roles.isM(hx.role)) { dawn.add("${hx.name} مافیا است!"); hamKillT = hh.id; hh.uses = 1 }
                else hh.uses = 1
            }
        }
        // جوکر: مرگ فقط با شات مافیا → پیروزی مافیا
        var jokByMafia = false
        val jokP = pl.firstOrNull { it.role == "joker" }
        if (jokerOut && jokP != null && !jokP.alive) {
            val other = sniperT == jokP.id || kalT == jokP.id || manT == jokP.id || zooT == jokP.id
            if (tgt == jokP.id && !other) jokByMafia = true
        }
        val nm = dead.joinToString(" و ") { it.name }
        val morning = (if (dead.isEmpty()) "امشب کسی از بازی خارج نشد." else "امشب $nm از بازی خارج شد.") +
            if (dawn.isNotEmpty()) " — " + dawn.joinToString(" — ") else ""
        synchronized(lock) { log.add(morning); night++ }
        say(if (dead.isEmpty()) 6 else if (dead.size > 1) 5 else 4, morning, false)
        if (manual) askCont("📢 اعلام صبح: " + morning)
        if (jokByMafia) finish("مافیا") else win()?.let { finish(it) }
    }

    private fun day() {
        val sil = silenced
        silenced = null
        if (sil != null) synchronized(lock) { log.add((byId(sil)?.name ?: "") + " امروز ساکت است.") }
        val ids = alive().map { it.id }.filter { it != sil }
        val pre = synchronized(lock) { val x = dayStartId; dayStartId = -1; x }
        val latch = CountDownLatch(1)
        synchronized(lock) {
            dayNo++; phase = "day"; queue.clear(); spoken.clear(); endDay = false; pickedNext = null
            endsAt = 0; askingStart = true; pendingStarter = -1; startLatch = latch
        }
        // ابتدا اعلام روز، سپس پرسش از میزبان؛ نوبت صحبت بعد از پاسخ شروع میشود.
        say(3, "روز شد. همه چشم‌ها را باز کنید.", false)
        push()
        var left = 45000L
        var last = System.currentTimeMillis()
        while (left > 0) {
            if (stopGame) break
            if (latch.await(100, TimeUnit.MILLISECONDS)) break
            val now = System.currentTimeMillis()
            if (paused) { last = now; continue }
            left -= now - last
            last = now
        }
        val chosen = synchronized(lock) { askingStart = false; startLatch = null; pendingStarter }
        val st = if (ids.isEmpty()) 0 else {
            val pick = if (chosen in ids) chosen else if (pre in ids) pre else -1
            if (pick >= 0) ids.indexOf(pick) else {
                val fallback = if (lastDayStarter > 0) ids.indexOf(lastDayStarter) + 1 else (speakStart + dayNo) % ids.size
                if (fallback in ids.indices) fallback else 0
            }
        }
        lastDayStarter = ids.getOrNull(st) ?: -1
        synchronized(lock) { queue.addAll(ids.drop(st) + ids.take(st)) }
        push()
        while (true) {
            if (stopGame) return
            val t = CountDownLatch(1)
            val sp = synchronized(lock) {
                if (endDay || queue.isEmpty()) null
                else { val x = byId(queue.removeAt(0)); speaker = x?.id ?: -1; turn = t; pickedNext = null;
                    val carry = x?.id?.let { chalCarry.remove(it) }
                    endsAt = System.currentTimeMillis() + (carry ?: speakMs); x }
            }
            if (sp == null) break
            if (!sp.alive) continue
            push()
            awaitL(t, speakMs + if (sp.id == keshishBonus) speakMs else 0)
            synchronized(lock) { spoken.add(sp.id) }
        }
        synchronized(lock) { speaker = -1; endsAt = 0; phase = "vote" }
        keshishBonus = null

        // ---- خواب نیمروزی: خنثی‌سازی بمب پس از صحبت‌های دور اول ----
        val btm = bombT
        if (btm != null) {
            val bx = byId(btm)
            if (bx != null && bx.alive) {
                val mh = pl.firstOrNull { it.role == "mohafez" && it.alive }
                var defused = false
                var exploded: P? = null
                if (mh != null && mh.id == btm) {
                    // بمب روی خودِ محافظ باشد: رمز به او گفته می‌شود و حتماً خنثی می‌شود
                    defused = true
                    synchronized(lock) { log.add("رمز خنثی‌سازی به محافظ گفته شد؛ بمب خنثی شد.") }
                } else {
                    var guesser: P? = null
                    if (mh != null) {
                        say(66, "خواب نیمروزی: محافظ بیدار شود.")
                        var sac = false
                        ask(listOf(mh.id),
                            { _ -> mapOf("kind" to "pick", "title" to "آیا برای نجات ${bx.name} فداکاری می‌کنی؟", "opts" to listOf("خیر", "بله")) },
                            { _, m -> sac = (m["t"] as? String) == "بله"; true },
                            voteMs)
                        say(21, "محافظ بخوابد.")
                        nap(1200)
                        if (sac) guesser = mh
                    }
                    if (guesser == null) guesser = bx
                    val g = guesser
                    var code = ""
                    ask(listOf(g.id),
                        { _ -> mapOf("kind" to "pick", "title" to "رمز خنثی‌سازی بمب (۱ تا ۴) را حدس بزن", "opts" to listOf("1", "2", "3", "4")) },
                        { _, m -> code = (m["t"] as? String) ?: ""; true },
                        voteMs)
                    if (code.toIntOrNull() == bombCode) defused = true
                    else exploded = g
                }
                bombT = null
                when {
                    defused -> { say(69, "بمب خنثی شد."); synchronized(lock) { log.add("بمب خنثی شد.") } }
                    exploded != null -> {
                        exploded.alive = false
                        say(0, "${exploded.name} منفجر شد و از بازی خارج شد.")
                        synchronized(lock) { log.add("${exploded.name} در انفجار بمب از بازی خارج شد.") }
                    }
                }
            } else bombT = null
        }

        // ---- شلیک تفنگ‌ها، پیش از رأی‌گیری (جنگی به سر برخورد می‌کند؛ زره و نامیرایی بی‌اثر؛ مشقی بدون اثر) ----
        val gto = gunTo
        gunTo = null
        val pto = pracTo.toList()
        pracTo.clear()
        if (gto != null) {
            val gh = byId(gto)
            if (gh == null || !gh.alive) {
                // گیرندهٔ تفنگ جنگی همان شب کشته شد؛ فرصت به تفنگدار برمی‌گردد
                say(70, "تفنگ جنگی شلیک نشد و به تفنگدار برگشت.")
                synchronized(lock) { log.add("تفنگ جنگی گیرندهٔ همین شب کشته شد؛ به تفنگدار برگشت.") }
            } else {
                say(72, "${gh.name} تفنگ در دست دارد؛ پیش از رأی‌گیری باید شلیک کند.")
                var shootT: Int? = null
                ask(listOf(gh.id),
                    { _ -> mapOf("kind" to "pick", "title" to "به چه کسی شلیک می‌کنی؟", "opts" to alive().filter { it != gh }.map { it.id }) },
                    { _, m -> val x = byId(m["t"]); if (x != null && x.alive && x != gh) shootT = x.id; true },
                    voteMs)
                val s = shootT
                if (s != null) {
                    val x = byId(s)!!
                    x.alive = false
                    say(0, "نوع تفنگ: جنگی. ${x.name} با شلیک تفنگ جنگی از بازی خارج شد.")
                    synchronized(lock) { log.add("${gh.name} به ${x.name} شلیک کرد؛ ${x.name} حذف شد.") }
                    pl.firstOrNull { it.role == "gun_smith" }?.uses = 1
                    if (x.role == "joker") synchronized(lock) { log.add("جوکر با تفنگ حذف شد؛ بازی ادامه دارد.") }
                    val w0 = win()
                    if (w0 != null) { finish(w0); return }
                }
            }
        }
        for (pid in pto) {
            if (pid == gto) continue
            val ph = byId(pid)
            if (ph == null || !ph.alive) continue
            say(72, "${ph.name} تفنگ در دست دارد؛ پیش از رأی‌گیری باید شلیک کند.")
            var pt2: Int? = null
            ask(listOf(ph.id),
                { _ -> mapOf("kind" to "pick", "title" to "به چه کسی شلیک می‌کنی؟", "opts" to alive().filter { it != ph }.map { it.id }) },
                { _, m -> val x = byId(m["t"]); if (x != null && x.alive && x != ph) pt2 = x.id; true },
                voteMs)
            say(71, "نوع تفنگ: مشقی. شلیک تفنگ مشقی هیچ اثری نداشت.")
            val t2n = byId(pt2)?.name
            synchronized(lock) { log.add("${ph.name} با تفنگ مشقی شلیک کرد به ${t2n ?: "هیچ"}؛ اثری نداشت.") }
        }


        // موکل وکیل: کاملاً از چرخهٔ رأی‌گیری خارج است (نه رأی می‌دهد، نه رأی می‌گیرد، نه به دفاعیه می‌رود)
        val al = alive().filter { it.id != vakilClient }
        val votes = HashMap<Int, Int>()
        val c = HashMap<Int, Int>()
        // خواب نیمروزی شهردار: یک‌بار در کل بازی، اگر دو نفر یا بیشتر رأی آورده باشند و خودش متهم نباشد
        fun mayorNap(accused: List<Int>): Pair<Boolean, Int?> {
            val mr = pl.firstOrNull { it.role == "mayor" && it.alive && it.uses == 0 } ?: return Pair(false, null)
            if (accused.size < 2 || accused.contains(mr.id)) return Pair(false, null)
            say(67, "خواب نیمروزی: شهردار بیدار شود.")
            var pick: Int? = null
            ask(listOf(mr.id),
                { _ -> mapOf("kind" to "pick", "title" to "خواب نیمروزی: رد کل رأی‌گیری یا خروج مستقیم یک متهم", "skip" to 1, "opts" to accused) },
                { _, m -> val t = byId(m["t"]); if (t != null && t.alive) pick = t.id; true },
                voteMs)
            mr.uses = 1
            say(41, "شهردار بخوابد.")
            nap(1200)
            return if (pick != null) Pair(false, pick) else Pair(true, null)
        }
        // خروج از بازی با رأی: جک نامیرا است، زره‌پوش زرهش می‌افتد، تروریست یک نفر را با خود می‌برد
        fun doEliminate(x: P): Boolean { // true → جوکر با رأی برنده شد
            if (x.role == "jack") {
                synchronized(lock) { log.add("${x.name} رأی آورد اما جک گنجشکه نامیراست؛ نقشش افشا شد و در بازی می‌ماند.") }
                return false
            }
            if (x.role == "arm" && x.armor) {
                x.armor = false; x.smith = false; x.role = "cit"
                synchronized(lock) { log.add("${x.name} اخراج شد؛ زرهش افتاد و به شهروند ساده تبدیل شد.") }
                return false
            }
            x.alive = false
            synchronized(lock) { log.add("${x.name} اخراج شد" + (if (revealRole) "؛ نقش: ${Roles.names[x.role]}" else "")) }
            if (x.role == "joker") return true
            if (x.role == "terrorist") {
                val opts = alive().map { it.id }
                if (opts.isNotEmpty()) {
                    say(68, "تروریست بیدار شود: یک نفر را با خود ببرد.")
                    var tk: Int? = null
                    ask(listOf(x.id),
                        { _ -> mapOf("kind" to "pick", "title" to "چه کسی را با خود می‌بری؟", "opts" to opts) },
                        { _, m -> val t = byId(m["t"]); if (t != null && t.alive) tk = t.id; true },
                        voteMs)
                    val t = tk?.let { byId(it) }
                    if (t != null && t.alive) {
                        when {
                            t.smith && t.armor ->
                                synchronized(lock) { log.add("زره آهنگر مانع خروج ${t.name} شد.") }
                            t.role == "arm" && t.armor -> {
                                t.armor = false; t.smith = false; t.role = "cit"
                                synchronized(lock) { log.add("${t.name} زرهش افتاد و به شهروند ساده تبدیل شد.") }
                            }
                            else -> {
                                t.alive = false
                                synchronized(lock) { log.add("${t.name} با تروریست از بازی خارج شد.") }
                                if (t.role == "joker") synchronized(lock) { log.add("جوکر با تروریست خارج شد؛ بازی ادامه دارد.") }
                            }
                        }
                    }
                }
            }
            return false
        }
        if (local) {
            fun tallyAsk(opts: List<Int>, title: String) {
                c.clear()
                ask(listOf(0), { _ -> mapOf("kind" to "tally", "title" to title, "opts" to opts) },
                    { _, m -> (m["tally"] as? Map<*, *>)?.forEach { (k, v) -> val id = (k as? String)?.toIntOrNull(); val cn = (v as? Number)?.toInt() ?: 0; if (id != null && id in opts && cn > 0) c[id] = cn }; true }, 0)
            }
            tallyAsk(al.map { it.id }, if (twoRound) "مرحله اول: تعداد رأی هر نفر" else "شمارش رأی‌ها")
            val (cancelNap, elimNap) = mayorNap(c.keys.filter { it != vakilClient }.toList())
            if (cancelNap) {
                synchronized(lock) { log.add("رأی‌گیری با فرمان شهردار ملغی شد؛ امروز کسی خارج نشد.") }
                c.clear()
            } else if (elimNap != null) {
                val x = byId(elimNap)!!
                synchronized(lock) { log.add("شهردار ${x.name} را مستقیماً خارج کرد.") }
                if (doEliminate(x)) { finish("دلقک"); return }
                c.clear()
            } else if (twoRound) {
                val need = (al.size + 1) / 2
                val defs = c.filter { it.value >= need }.keys.toList()
                synchronized(lock) { log.add(if (defs.isEmpty()) "کسی به دفاعیه نرفت." else "به دفاعیه رفتند: " + defs.joinToString("، ") { byId(it)?.name ?: "" }) }
                if (defs.isEmpty()) c.clear() else {
                    synchronized(lock) { defense = true; phase = "day"; queue.clear(); queue.addAll(defs); spoken.clear(); pickedNext = null; endDay = false }
                    push()
                    while (true) {
                        val id = synchronized(lock) { if (queue.isEmpty()) null else queue.removeAt(0) } ?: break
                        val t2 = CountDownLatch(1)
                        synchronized(lock) { speaker = id; turn = t2; endsAt = System.currentTimeMillis() + speakMs; pickedNext = null }
                        push(); awaitL(t2, speakMs)
                        synchronized(lock) { spoken.add(id) }
                    }
                    synchronized(lock) { speaker = -1; endsAt = 0; defense = false; phase = "vote"; pickedNext = null }
                    tallyAsk(defs, "مرحله دوم: فقط بین دفاعیه‌کنندگان (خودشان رأی نمی‌دهند)")
                }
            }
        } else {
            ask(al.map { it.id },
                { q -> if (votes.containsKey(q.id)) mapOf("kind" to "wait", "n" to votes.size, "total" to al.size)
                    else mapOf("kind" to "vote", "opts" to alive().filter { it != q && it.id != vakilClient }.map { it.id }) },
                { q, m -> votes[q.id] = (m["t"] as? Number)?.toInt() ?: -1; votes.size >= al.size }, voteMs)
            votes.forEach { (voter, t) -> if (t >= 0) c[t] = (c[t] ?: 0) + (if (byId(voter)?.role == "mayor") 2 else 1) }
            val (cancelNap, elimNap) = mayorNap(c.keys.filter { it != vakilClient }.toList())
            if (cancelNap) {
                synchronized(lock) { log.add("رأی‌گیری با فرمان شهردار ملغی شد؛ امروز کسی خارج نشد.") }
                c.clear()
            }
            if (elimNap != null) {
                c.clear()
                val x = byId(elimNap)!!
                synchronized(lock) { log.add("شهردار ${x.name} را مستقیماً خارج کرد.") }
                if (doEliminate(x)) { finish("دلقک"); return }
            }
        }
        val mx = c.values.maxOrNull() ?: 0
        val top = c.filter { it.value == mx }.keys
        var jokerWin = false
        if (showVotes && !local) synchronized(lock) { log.add("رأی‌ها: " + votes.entries.joinToString("، ") { (byId(it.key)?.name ?: "") + "←" + (if (it.value >= 0) byId(it.value)?.name ?: "" else "ممتنع") }) }
        if (mx > 0 && top.size == 1) {
            val x = byId(top.first())!!
            if (doEliminate(x)) jokerWin = true
        } else if (mx > 0) synchronized(lock) { log.add("رأی‌ها مساوی بود؛ کسی اخراج نشد.") }
        else synchronized(lock) { log.add("کسی رأی نیاورد؛ کسی اخراج نشد.") }
        if (jokerWin) { finish("دلقک"); return }
        val w = win()
        if (w != null) finish(w) else push()
    }

    private fun run() {
        try {
            reveal(); if (stopGame) return
            introDay(); if (stopGame) return
            intro(); if (stopGame) return
            day(); if (stopGame) return
            while (winner == null && !stopGame) { night(); if (winner != null || stopGame) break; day() }
        } catch (e: Exception) { e.printStackTrace() }
    }
}
