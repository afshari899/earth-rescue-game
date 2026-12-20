package com.earthrescue.game

import android.content.Context
import android.graphics.*
import android.media.AudioManager
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.ToneGenerator
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.*
import kotlin.random.Random

class EarthRescueView(context: Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val prefs = context.getSharedPreferences("earth_rescue", Context.MODE_PRIVATE)
    private val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 35)
    private enum class Screen { MENU, LEVELS, SHOP, PLAY, PAUSE, WIN, OVER }
    private enum class Pickup { COIN, HEART, SHIELD, CRYSTAL }
    private enum class EnemyType { BLOB, WALKER, SCORPION, GOLEM, DRONE, SENTINEL, FLYER, FLYING_SHOOTER, FOREST_BOSS, DESERT_BOSS, ICE_BOSS, CITY_BOSS, SKY_BOSS }
    private data class Platform(val x: Float, val y: Float, val width: Float, val height: Float)
    private data class PickupItem(var x: Float, var y: Float, val kind: Pickup, var taken: Boolean = false)
    private data class Enemy(var x: Float, var y: Float, var direction: Float, val type: EnemyType = EnemyType.BLOB, var hp: Int = 1, var attackCooldown: Float = 1f, var alive: Boolean = true, val flying: Boolean = false, var flightBaseY: Float = y)
    private data class EnemyBullet(var x: Float, var y: Float, val vx: Float, val vy: Float, var life: Float = 2.2f)
    private data class Bullet(var x: Float, var y: Float, val vx: Float, var life: Float = 1.8f)
    private data class Particle(var x: Float, var y: Float, var vx: Float, var vy: Float, var life: Float, val color: Int)

    private var screen = Screen.MENU
    private var musicTrack: AudioTrack? = null
    private var musicReady = false
    private var musicMode = ""
    private var musicVolumeLevel = prefs.getInt("music_volume_level", 2).coerceIn(0, 3)
    private var soundEffectsEnabled = prefs.getBoolean("sound_effects_enabled", true)
    private var hostInForeground = true
    private var endlessMode = false
    private var endlessSegments = 0
    private var endlessScoreRemainder = 0f
    private var endlessBest = prefs.getInt("endless_best", 0)
    private var selectedSkin = prefs.getInt("selected_skin", 0).coerceIn(0, 12)
    private val orangeFlameUnlockScore = 25000
    private val endlessSkinUnlockScore = 70000
    private var ownedSkins = (prefs.getStringSet("owned_skins", setOf<String>("0")) ?: setOf<String>("0")).toMutableSet().apply {
        // Migrate old saves: the former 80k unlock no longer bypasses the new 100k challenge.
        if (endlessBest < orangeFlameUnlockScore) remove("12")
        if (endlessBest < endlessSkinUnlockScore) remove("11")
    }
    private var campaignComplete = prefs.getBoolean("campaign_complete", false)

    init {
        if (selectedSkin.toString() !in ownedSkins && !(selectedSkin == 9 && campaignComplete)) {
            selectedSkin = 0
            prefs.edit().putInt("selected_skin", 0).apply()
        }
        prefs.edit().putStringSet("owned_skins", ownedSkins.toSet()).apply()
    }
    private val skinNames = arrayOf(
        "سبز پیش‌فرض", "آبی یخی", "طلایی", "بنفش", "آتشین",
        "شوخ‌طبع", "جنگجوی سپردار", "پیراهن سرمه‌ای", "پیراهن سپید", "پادشاه", "نینجا", "شبح آذرخش", "شعله نارنجی"
    )
    private val skinPrices = intArrayOf(0,80,150,240,350,500,650,750,750,0,450,0,0)
    private val skinBodies = intArrayOf(
        Color.rgb(29,174,128), Color.rgb(55,145,220), Color.rgb(219,153,42), Color.rgb(139,87,198), Color.rgb(211,76,57),
        Color.rgb(95,48,145), Color.rgb(107,67,35), Color.rgb(22,51,132), Color.rgb(238,239,244), Color.rgb(214,174,60), Color.rgb(39,44,55), Color.rgb(26,42,67), Color.rgb(238,105,24)
    )
    private val skinCaps = intArrayOf(
        Color.rgb(238,91,67), Color.rgb(80,224,245), Color.rgb(255,217,90), Color.rgb(218,161,255), Color.rgb(70,42,45),
        Color.rgb(55,186,91), Color.rgb(220,154,54), Color.rgb(165,20,47), Color.rgb(232,232,240), Color.rgb(255,224,111), Color.rgb(244,119,38), Color.rgb(66,232,255), Color.rgb(255,176,35)
    )
    private val skinAccents = intArrayOf(
        Color.TRANSPARENT, Color.WHITE, Color.WHITE, Color.rgb(225,193,255), Color.rgb(255,203,69),
        Color.rgb(65,207,93), Color.rgb(232,196,116), Color.rgb(170,24,51), Color.rgb(229,190,69), Color.rgb(255,238,168), Color.rgb(243,120,40), Color.rgb(115,248,255), Color.rgb(255,224,112)
    )
    private var sw = 1f
    private var sh = 1f
    private var level = 1
    private var unlocked = prefs.getInt("unlocked", 1).coerceIn(1, 25)
    private var best = prefs.getInt("best", 0)
    private var score = 0
    private var coins = prefs.getInt("coins", 0)
    private var crystals = 0
    private var targetCrystals = 0
    private var missionMessage = ""
    private var missionMessageTime = 0f
    private var lives = 3
    private var worldWidth = 4200f
    private var camera = 0f
    private var px = 110f
    private var py = 0f
    private var safeX = 100f
    private var safeY = 0f
    private var vx = 0f
    private var vy = 0f
    private var grounded = false
    private var facing = 1f
    private var shield = 0f
    private var invulnerable = 0f
    private var moveLeft = false
    private var moveRight = false
    private var jumpHeld = false
    private var jumpQueued = false
    private var jumpBuffer = 0f
    private var lastFrame = 0L
    private var elapsed = 0f
    private var shootCooldown = 0f
    private val platforms = mutableListOf<Platform>()
    private val pickups = mutableListOf<PickupItem>()
    private val enemies = mutableListOf<Enemy>()
    private val enemyBullets = mutableListOf<EnemyBullet>()
    private val bullets = mutableListOf<Bullet>()
    private val particles = mutableListOf<Particle>()
    private val buttons = HashMap<String, RectF>()
    private val random = Random.Default
    private val sky = intArrayOf(Color.rgb(99,190,235), Color.rgb(255,173,104), Color.rgb(57,95,142), Color.rgb(105,188,153), Color.rgb(37,54,93), Color.rgb(125,94,170), Color.rgb(45,126,150), Color.rgb(190,110,125), Color.rgb(72,112,76), Color.rgb(35,47,83))
    private val ground = intArrayOf(Color.rgb(75,166,91), Color.rgb(190,119,63), Color.rgb(91,110,143), Color.rgb(59,145,111), Color.rgb(82,91,126), Color.rgb(119,85,155), Color.rgb(49,142,151), Color.rgb(176,87,104), Color.rgb(93,135,72), Color.rgb(59,68,105))
    private val chapterNames = arrayOf("جنگل سبز", "بیابان داغ", "کوهستان یخی", "شهر پاک", "جزیره آسمانی")
    private val bossNames = arrayOf("نگهبان ریشه‌ها", "سلطان عقرب", "غول یخی", "فرمانده آهنی", "نگهبان آسمان")
    private val levelNames = arrayOf(
        "مسیر جنگلی", "رودخانه پنهان", "پل چوبی", "غار ریشه‌ها", "نگهبان جنگل",
        "شنزار داغ", "ویرانه‌های طلایی", "طوفان شن", "دره مارها", "عقرب بزرگ",
        "گذرگاه یخ", "غار بلورها", "طوفان برفی", "قله شکسته", "غول یخی",
        "خیابان آلوده", "کارخانه متروک", "پشت‌بام‌ها", "نیروگاه پاک", "ربات نگهبان",
        "جزیره شناور", "پل ابرها", "معبد باد", "قلعه آسمانی", "نگهبان آسمان"
    )
    private val platformTop = intArrayOf(Color.rgb(94,205,111), Color.rgb(239,184,86), Color.rgb(179,222,247), Color.rgb(118,228,175), Color.rgb(132,207,255))
    private fun chapterIndex() = if(endlessMode) ((endlessSegments / 12) % 5) else ((level - 1) / 5).coerceIn(0, 4)
    private fun endlessDifficulty() = (1f + ((score - 1000).coerceAtLeast(0) / 9000f)).coerceIn(1f, 2.6f)
    private fun isBoss(type: EnemyType) = type==EnemyType.FOREST_BOSS || type==EnemyType.DESERT_BOSS || type==EnemyType.ICE_BOSS || type==EnemyType.CITY_BOSS || type==EnemyType.SKY_BOSS

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        sw = width.toFloat().coerceAtLeast(1f)
        sh = height.toFloat().coerceAtLeast(1f)
        val now = SystemClock.elapsedRealtime()
        val dt = if (lastFrame == 0L) 0.016f else ((now-lastFrame)/1000f).coerceIn(0f,0.033f)
        lastFrame = now
        if (screen == Screen.PLAY) update(dt)
        ensureMusic()
        drawBackground(canvas)
        when (screen) {
            Screen.MENU -> drawMenu(canvas)
            Screen.LEVELS -> drawLevels(canvas)
            Screen.SHOP -> drawShop(canvas)
            Screen.PLAY -> { drawWorld(canvas); drawHud(canvas); drawControls(canvas) }
            Screen.PAUSE -> { drawWorld(canvas); drawHud(canvas); drawOverlay(canvas,"توقف بازی","ادامه","خروج به منو") }
            Screen.WIN -> { drawWorld(canvas); drawOverlay(canvas,"مرحله کامل شد!","مرحله بعد","انتخاب مرحله") }
            Screen.OVER -> drawOverlay(canvas,"فرصت‌ها تمام شد!","تلاش دوباره","منوی اصلی")
        }
        if (screen == Screen.PLAY) postInvalidateOnAnimation()
    }

    private fun color(c: Canvas, value: Int) { p.color = value; p.style = Paint.Style.FILL; c.drawColor(value) }
    private fun round(c: Canvas, r: RectF, radius: Float, col: Int) { p.color=col; p.style=Paint.Style.FILL; c.drawRoundRect(r,radius,radius,p) }
    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, col: Int=Color.WHITE, align: Paint.Align=Paint.Align.CENTER) {
        p.color=col; p.textSize=size; p.typeface=Typeface.create("sans-serif-rounded",Typeface.BOLD); p.textAlign=align; p.setShadowLayer(3f,1f,2f,Color.argb(90,0,0,0)); c.drawText(s,x,y,p); p.clearShadowLayer()
    }

    private fun drawBackground(c: Canvas) {
        val idx=chapterIndex()
        val night=if(endlessMode) (endlessSegments/9)%2==1 else level%2==0
        val top=if(night) Color.rgb(12,20,48) else sky[idx]
        val bottom=if(night) Color.rgb(35,42,82) else Color.rgb(19,42,76)
        val shader=LinearGradient(0f,0f,0f,sh,top,bottom,Shader.TileMode.CLAMP)
        p.shader=shader; c.drawRect(0f,0f,sw,sh,p); p.shader=null

        if(night) {
            // Crescent moon and a stable field of stars; even-numbered stages are night stages.
            val mx=sw*.82f; val my=sh*.18f
            p.color=Color.argb(45,218,231,255); c.drawCircle(mx,my,sh*.085f,p)
            p.color=Color.rgb(238,244,208); c.drawCircle(mx,my,sh*.052f,p)
            p.color=top; c.drawCircle(mx+sh*.025f,my-sh*.022f,sh*.045f,p)
            for(i in 0 until 34) {
                val sx=((i*97f+23f)%sw)
                val sy=sh*(.045f+((i*37f)%43f)/100f)
                val radius=if(i%5==0) 3.2f else 1.8f
                p.color=Color.argb((145+((i*19)%110)),218,232,255)
                c.drawCircle(sx,sy+sin(elapsed*.8f+i)*2f,radius,p)
            }
        } else {
            // Warm sun for daytime stages.
            p.color=Color.argb(75,255,255,220); c.drawCircle(sw*.82f,sh*.18f,sh*.09f,p)
            p.color=Color.rgb(255,235,167); c.drawCircle(sw*.82f,sh*.18f,sh*.055f,p)
        }

        // Layered parallax hills.
        for(i in 0..5) {
            val x=((i*sw*.28f-(camera*.12f)% (sw*1.7f))%(sw*1.7f))-sw*.2f
            p.color=if(night) Color.argb(155,9,24,51) else Color.argb(110,25,75,92)
            val path=Path()
            path.moveTo(x,sh*.72f); path.quadTo(x+sw*.12f,sh*.42f,x+sw*.25f,sh*.72f); path.lineTo(x+sw*.4f,sh); path.lineTo(x-sw*.1f,sh); path.close(); c.drawPath(path,p)
        }
        drawChapterDecor(c,idx,night)

        if(!night) {
            for(i in 0..5) {
                val x=((i*sw*.31f-(camera*.2f)%(sw*1.9f))%(sw*1.9f))-sw*.12f
                p.color=Color.argb(170,255,255,255)
                c.drawCircle(x,sh*(.17f+(i%3)*.07f),sh*.035f,p)
                c.drawCircle(x+sh*.04f,sh*(.16f+(i%3)*.07f),sh*.045f,p)
                c.drawCircle(x+sh*.085f,sh*(.18f+(i%3)*.07f),sh*.032f,p)
            }
        }
    }

    private fun drawChapterDecor(c: Canvas, chapter: Int, night: Boolean) {
        val baseY=sh*.73f
        for(i in 0..4) {
            val x=((i*sw*.34f-camera*.28f)%(sw*1.8f)+sw*1.8f)%(sw*1.8f)-sw*.12f
            when(chapter) {
                0 -> { // Forest trees
                    p.color=if(night) Color.rgb(12,48,48) else Color.rgb(40,112,76)
                    c.drawRect(x+sw*.035f,baseY-sh*.09f,x+sw*.055f,baseY,p)
                    c.drawCircle(x+sw*.045f,baseY-sh*.10f,sw*.045f,p)
                    c.drawCircle(x+sw*.018f,baseY-sh*.075f,sw*.032f,p)
                }
                1 -> { // Desert cactus silhouettes
                    p.color=if(night) Color.rgb(26,48,64) else Color.rgb(70,113,80)
                    c.drawRoundRect(x+sw*.035f,baseY-sh*.11f,x+sw*.055f,baseY,8f,8f,p)
                    c.drawRect(x+sw*.005f,baseY-sh*.08f,x+sw*.035f,baseY-sh*.06f,p)
                    c.drawRect(x+sw*.005f,baseY-sh*.08f,x+sw*.015f,baseY-sh*.035f,p)
                    c.drawRect(x+sw*.055f,baseY-sh*.09f,x+sw*.085f,baseY-sh*.07f,p)
                    c.drawRect(x+sw*.075f,baseY-sh*.09f,x+sw*.085f,baseY-sh*.045f,p)
                }
                2 -> { // Ice peaks
                    val peak=Path(); peak.moveTo(x,baseY); peak.lineTo(x+sw*.08f,baseY-sh*.18f); peak.lineTo(x+sw*.16f,baseY); peak.close()
                    p.color=if(night) Color.rgb(37,53,91) else Color.rgb(170,210,231); c.drawPath(peak,p)
                    p.color=Color.rgb(235,247,255)
                    val snow=Path(); snow.moveTo(x+sw*.055f,baseY-sh*.12f); snow.lineTo(x+sw*.08f,baseY-sh*.18f); snow.lineTo(x+sw*.11f,baseY-sh*.12f); snow.lineTo(x+sw*.09f,baseY-sh*.135f); snow.close(); c.drawPath(snow,p)
                }
                3 -> { // Distant city buildings
                    p.color=if(night) Color.rgb(21,40,67) else Color.rgb(74,114,126)
                    val h=sh*(.09f+(i%3)*.035f)
                    c.drawRect(x+sw*.015f,baseY-h,x+sw*.09f,baseY,p)
                    if(night) {
                        p.color=Color.rgb(246,205,111)
                        for(row in 0..2) for(col in 0..1) c.drawRect(x+sw*(.03f+col*.028f),baseY-h+row*sh*.025f,x+sw*(.04f+col*.028f),baseY-h+row*sh*.025f+sh*.012f,p)
                    }
                }
                else -> { // Floating islands in the sky
                    p.color=if(night) Color.rgb(40,51,86) else Color.rgb(91,151,154)
                    c.drawOval(x,baseY-sh*.10f,x+sw*.15f,baseY-sh*.045f,p)
                    val island=Path(); island.moveTo(x+sw*.035f,baseY-sh*.06f); island.lineTo(x+sw*.075f,baseY+sh*.015f); island.lineTo(x+sw*.11f,baseY-sh*.06f); island.close(); c.drawPath(island,p)
                }
            }
        }
    }

    private fun ensureMusic() {
        // Menu and skin shop have music; leaving the app always stops playback.
        if (!hostInForeground || screen == Screen.PAUSE || screen == Screen.WIN || screen == Screen.OVER) {
            if (musicTrack != null || musicReady) stopMusic()
            return
        }
        val nextMode = when {
            screen == Screen.PLAY && !endlessMode && enemies.any { it.alive && isBoss(it.type) && abs(it.x-px)<900f } -> "boss"
            screen == Screen.PLAY -> "game"
            else -> "menu"
        }
        if(musicReady && musicMode==nextMode) {
            if(musicTrack?.playState != AudioTrack.PLAYSTATE_PLAYING) runCatching { musicTrack?.play() }
            return
        }
        stopMusic()
        runCatching {
            val sampleRate=22050
            val noteLength=sampleRate/4
            val melody=when(nextMode) {
                "menu" -> intArrayOf(523,659,784,659,587,698,880,698,523,659,784,988,880,784,659,587,523,587,659,784,659,587,523,440,494,587,659,784,880,784,659,587)
                "boss" -> intArrayOf(196,247,294,370,330,294,247,220,196,294,370,440,392,370,330,294,220,262,330,392,370,330,294,247,196,247,294,392,440,392,330,294)
                else -> intArrayOf(392,494,587,659,587,494,440,523,659,784,659,587,494,587,698,784,698,587,523,440,494,587,659,587,523,440,392,494,587,698,659,494)
            }
            val bass=when(nextMode) {
                "menu" -> intArrayOf(131,131,165,165,147,147,196,196,110,110,147,147,123,123,165,165)
                "boss" -> intArrayOf(98,98,123,123,110,110,147,147,82,82,110,110,98,98,123,123)
                else -> intArrayOf(98,98,123,123,110,110,147,147,87,87,110,110,98,98,131,131)
            }
            val pcm=ShortArray(noteLength*melody.size)
            for(i in pcm.indices) {
                val step=i/noteLength
                val local=(i%noteLength).toFloat()/sampleRate
                val note=melody[step].toDouble()
                val bassNote=bass[(step/2)%bass.size].toDouble()
                val edge=min(local/.012f,(.25f-local)/.012f).coerceIn(0f,1f)
                val harmonics=if(nextMode=="boss") .24 else .14
                val melodyWave=sin(2.0*PI*note*local)*.72+sin(4.0*PI*note*local)*harmonics
                val bassWave=sin(2.0*PI*bassNote*(i.toDouble()/sampleRate))*.34
                val sample=(melodyWave+bassWave)*edge*3600.0
                pcm[i]=sample.toInt().coerceIn(-32768,32767).toShort()
            }
            val track=AudioTrack(AudioManager.STREAM_MUSIC,sampleRate,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT,pcm.size*2,AudioTrack.MODE_STATIC)
            track.write(pcm,0,pcm.size)
            track.setLoopPoints(0,pcm.size,-1)
            track.setVolume(currentMusicVolume())
            musicTrack=track
            musicReady=true
            musicMode=nextMode
            track.play()
        }
    }

    private fun currentMusicVolume(): Float = floatArrayOf(0f, 0.10f, 0.18f, 0.28f)[musicVolumeLevel]

    private fun playSfx(toneType: Int, durationMs: Int) {
        if (soundEffectsEnabled) runCatching { tone.startTone(toneType, durationMs) }
    }

    private fun cycleMusicVolume() {
        musicVolumeLevel = (musicVolumeLevel + 1) % 4
        prefs.edit().putInt("music_volume_level", musicVolumeLevel).apply()
        runCatching { musicTrack?.setVolume(currentMusicVolume()) }
    }

    private fun toggleSoundEffects() {
        soundEffectsEnabled = !soundEffectsEnabled
        prefs.edit().putBoolean("sound_effects_enabled", soundEffectsEnabled).apply()
        if (!soundEffectsEnabled) runCatching { tone.stopTone() }
    }

    private fun stopMusic() {
        runCatching { musicTrack?.stop() }
        runCatching { musicTrack?.release() }
        musicTrack=null
        musicReady=false
        musicMode=""
    }

    fun onHostPause() {
        hostInForeground = false
        stopMusic()
    }

    fun onHostResume() {
        hostInForeground = true
        invalidate()
        ensureMusic()
    }

    private fun buyOrSelectSkin(index: Int) {
        if(index !in skinNames.indices) return
        val key=index.toString()
        if(index==11 && "11" !in ownedSkins) {
            missionMessage="برای باز کردن شبح آذرخش، در یک دور بی‌پایان به ۷۰٬۰۰۰ امتیاز برس!"
            missionMessageTime=2.8f
            return
        }
        if(index==12 && "12" !in ownedSkins) {
            missionMessage="برای باز کردن شعله نارنجی، در یک دور بی‌پایان به ۲۵٬۰۰۰ امتیاز برس!"
            missionMessageTime=2.8f
            return
        }
        if(index==9 && !campaignComplete) {
            missionMessage="اسکین پادشاه پس از پایان هر ۲۵ مرحله باز می‌شود!"
            missionMessageTime=2.2f
            return
        }
        if(key !in ownedSkins) {
            val price=skinPrices[index]
            if(coins<price) {
                missionMessage="سکه کافی نداری!"
                missionMessageTime=1.8f
                return
            }
            coins-=price
            ownedSkins.add(key)
            prefs.edit().putInt("coins",coins).putStringSet("owned_skins",ownedSkins.toSet()).apply()
        }
        selectedSkin=index
        prefs.edit().putInt("selected_skin",selectedSkin).putStringSet("owned_skins",ownedSkins.toSet()).apply()
        missionMessage="اسکین "+skinNames[index]+" انتخاب شد"
        missionMessageTime=1.5f
    }

    private fun makeLevel(n: Int) {
        platforms.clear(); pickups.clear(); enemies.clear(); enemyBullets.clear(); bullets.clear(); particles.clear()
        level=n.coerceIn(1,25); worldWidth=6900f+(level-1)*230f
        crystals=0; targetCrystals=0; missionMessage=""; missionMessageTime=0f
        var endX=0f
        var previousY=sh*.78f
        var segmentIndex=0
        val chapter=chapterIndex()
        val heightRange=when(chapter) { 0->.10f; 1->if(level>=8) .065f else .075f; 2->.17f; 3->.09f; else->.19f }
        while(endX<worldWidth) {
            // Stage 1 is a jump tutorial: the first broad platform is followed by a guaranteed, reachable pit.
            val gap=if(endlessMode) 0f else when {
                level==1 && endX==0f -> 0f
                level==1 && endX>0f && endX<900f -> 112f
                level==1 && endX>=900f && segmentIndex%4==0 -> 105f
                level>=2 && endX>650f && segmentIndex%5==2 -> (if(chapter==1 && level>=8) 104f+level else 118f+level*2f).coerceAtMost(if(chapter==1 && level>=8) 132f else 165f)
                level==2 && endX>650f && random.nextFloat()<.14f -> 92f
                endX>650f && random.nextFloat()<(.075f+level*.006f) -> (58f+level*3f)
                else -> 0f
            }
            val width=if(level==1 && endX==0f) 540f else (310f+random.nextFloat()*230f-level*4f).coerceAtLeast(215f)
            val rawY=sh*.77f-random.nextFloat()*sh*heightRange
            val y=if(gap==0f) rawY.coerceIn(previousY-34f,previousY+34f) else rawY.coerceIn(sh*.62f,sh*.78f)
            val start=endX+gap
            platforms.add(Platform(start,y,width,sh*.38f))
            if(level==1 && gap>0f) {
                // Three guide coins show the player the arc to jump across the first pit.
                pickups.add(PickupItem(endX+gap*.28f,previousY-105f,Pickup.COIN))
                pickups.add(PickupItem(endX+gap*.55f,previousY-145f,Pickup.COIN))
                pickups.add(PickupItem(endX+gap*.82f,y-100f,Pickup.COIN))
            }
            var cx=start+75f
            while(cx<start+width-30f) {
                if(random.nextFloat()<.24f) pickups.add(PickupItem(cx,y-55f-random.nextFloat()*35f,Pickup.COIN))
                if(random.nextFloat()<(.12f+level*.012f)) pickups.add(PickupItem(cx+22f,y-105f,Pickup.CRYSTAL))
                cx+=105f
            }
            if(endX>420f) {
                val spawnChance=when {
                    level==1 -> .16f
                    level==2 -> .38f
                    chapter==1 && level>=8 -> (.32f+level*.009f).coerceAtMost(.43f)
                    else -> (.46f+level*.016f).coerceAtMost(.90f)
                }
                val tutorialEnemy=level==1 && (segmentIndex==1 || segmentIndex==5 || segmentIndex==9)
                val aerialAmbush=segmentIndex>1 && segmentIndex%(if(chapter==1 && level>=8) 7 else 5)==2
                val tacticalWave=level>=2 && segmentIndex>1 && segmentIndex%(if(chapter==1 && level>=8) 6 else 4)==1
                if(random.nextFloat()<spawnChance || tutorialEnemy || aerialAmbush || tacticalWave || (level>=3 && segmentIndex==2)) {
                    val kind=if(aerialAmbush) EnemyType.FLYING_SHOOTER else when(chapter) {
                        0 -> when { random.nextFloat()<.28f -> EnemyType.FLYER; random.nextFloat()<.34f -> EnemyType.WALKER; else -> EnemyType.BLOB }
                        1 -> if(random.nextFloat()<.30f) EnemyType.FLYING_SHOOTER else EnemyType.SCORPION
                        2 -> if(random.nextFloat()<.34f) EnemyType.FLYING_SHOOTER else EnemyType.GOLEM
                        3 -> if(random.nextFloat()<.40f) EnemyType.FLYING_SHOOTER else EnemyType.DRONE
                        else -> if(random.nextFloat()<.48f) EnemyType.FLYING_SHOOTER else EnemyType.SENTINEL
                    }
                    val mainX=start+width*.66f
                    enemies.add(makeEnemy(mainX,y,if(random.nextBoolean()) 1f else -1f,kind))
                    // From stage 3 onward, enemy groups contain two enemies instead of isolated singles.
                    val addSecondEnemy = if(chapter==1 && level>=8) level>=10 && segmentIndex%5==0 else level>=3 && (segmentIndex%3==0 || segmentIndex==2)
                    if(addSecondEnemy) {
                        val secondType=if(chapter==0) EnemyType.WALKER else kind
                        enemies.add(makeEnemy(start+width*.30f,y,if(random.nextBoolean()) 1f else -1f,secondType))
                    }
                }
            }
            if(random.nextFloat()<.15f) pickups.add(PickupItem(start+width*.45f,y-105f,if(random.nextBoolean()) Pickup.HEART else Pickup.SHIELD))
            endX=start+width
            previousY=y
            segmentIndex++
        }
        worldWidth=endX+420f
        platforms.add(Platform(worldWidth-420f,previousY,420f,sh*.4f))
        pickups.add(PickupItem(worldWidth-180f,previousY-105f,Pickup.COIN))
        if(level%5==0) {
            val bossType=when(chapter) {
                0 -> EnemyType.FOREST_BOSS
                1 -> EnemyType.DESERT_BOSS
                2 -> EnemyType.ICE_BOSS
                3 -> EnemyType.CITY_BOSS
                else -> EnemyType.SKY_BOSS
            }
            val arenaTarget=worldWidth-850f
            val arena=platforms.minByOrNull { abs((it.x+it.width*.5f)-arenaTarget) } ?: platforms.last()
            val bossX=(arena.x+arena.width*.5f).coerceIn(arena.x+55f,arena.x+arena.width-55f)
            enemies.add(makeEnemy(bossX,arena.y,-1f,bossType))
        }
        targetCrystals=pickups.count { it.kind==Pickup.CRYSTAL }.coerceAtLeast(1)
        px=100f; py=sh*.4f; vx=0f; vy=0f; camera=0f; grounded=false; shield=0f; invulnerable=1.5f; elapsed=0f; shootCooldown=1.2f
        safeX=px
        safeY=(platforms.firstOrNull { px>=it.x && px<=it.x+it.width }?.y ?: sh*.77f)-17f
        py=safeY
        grounded=true
        if(level==1) {
            missionMessage="آموزش: برای رد شدن از چاله، دکمهٔ پرش را بزن!"
            missionMessageTime=5f
        } else if(level==2) {
            missionMessage="این مرحله کمی سخت‌تر است؛ مراقب دشمن باش!"
            missionMessageTime=3.5f
        } else if(level%5==0) {
            missionMessage="نبرد پایانی فصل: ${bossNames[chapter]}! خروجی پس از شکست رئیس باز می‌شود."
            missionMessageTime=5f
        }
    }

    private fun makeEnemy(x: Float, floorY: Float, direction: Float, type: EnemyType): Enemy {
        val hp=when { isBoss(type) -> 8 + chapterIndex()*2; type==EnemyType.GOLEM -> 2; else -> 1 }
        val shooter=type==EnemyType.SCORPION || type==EnemyType.DRONE || type==EnemyType.SENTINEL || type==EnemyType.FLYING_SHOOTER || isBoss(type)
        val cooldown=if(shooter) if(isBoss(type)) 1.0f+random.nextFloat()*.4f else if(chapterIndex()==1 && level>=8) 1.9f+random.nextFloat()*.8f else 1.2f+random.nextFloat()*1.1f else 99f
        val flying=type==EnemyType.FLYER || type==EnemyType.FLYING_SHOOTER || type==EnemyType.SKY_BOSS
        val flightY=floorY-145f-random.nextFloat()*35f
        return Enemy(x,if(flying) flightY else floorY,direction,type,hp,cooldown,true,flying,flightY)
    }

    private fun defeatEnemy(enemy: Enemy, points: Int) {
        if(!enemy.alive) return
        if(enemy.hp>1) {
            enemy.hp--
            missionMessage=if(isBoss(enemy.type)) "به رئیس فصل ضربه زدی! جان باقی‌مانده: ${enemy.hp}" else "دشمن زره‌دار آسیب دید!"
            missionMessageTime=1.2f
            return
        }
        enemy.alive=false
        score+=if(isBoss(enemy.type)) 250 else points
        if(isBoss(enemy.type)) {
            repeat(5) { i -> pickups.add(PickupItem(enemy.x+(i-2)*34f,enemy.y-72f,Pickup.COIN)) }
            missionMessage="رئیس فصل شکست خورد! +۲۵۰ امتیاز و ۵ سکه"
            missionMessageTime=3.5f
        }
        val dropChance=when(enemy.type) {
            EnemyType.BLOB, EnemyType.WALKER, EnemyType.FLYER -> .72f
            EnemyType.GOLEM, EnemyType.SENTINEL -> .9f
            else -> .42f
        }
        if(random.nextFloat()<dropChance) {
            pickups.add(PickupItem(enemy.x,if(enemy.flying) enemy.y else enemy.y-70f,Pickup.COIN))
            missionMessage="دشمن شکست خورد؛ سکه انداخت!"
            missionMessageTime=1.4f
        }
        repeat(7) { particles.add(Particle(enemy.x,enemy.y-25f,random.nextFloat()*240f-120f,-random.nextFloat()*230f,.45f,Color.YELLOW)) }
        playSfx(ToneGenerator.TONE_PROP_ACK,80)
    }

    private fun startGame(n: Int) {
        endlessMode=false
        score=0; lives=3; makeLevel(n); screen=Screen.PLAY; lastFrame=SystemClock.elapsedRealtime(); invalidate()
    }

    private fun startEndless() {
        endlessMode=true
        endlessSegments=0
        endlessScoreRemainder=0f
        score=0; lives=3
        makeLevel(1)
        endlessMode=true
        screen=Screen.PLAY
        lastFrame=SystemClock.elapsedRealtime()
        missionMessage="حالت بی‌پایان شروع شد؛ تا جایی که می‌توانی زنده بمان!"
        missionMessageTime=3f
        invalidate()
    }

    private fun extendEndlessWorld() {
        val last=platforms.maxByOrNull { it.x+it.width } ?: return
        var x=last.x+last.width
        var previousY=last.y
        val difficulty=endlessDifficulty()
        val chapter=chapterIndex()
        repeat(9) {
            val gap=if(endlessSegments>0 && endlessSegments%5==3) (118f+difficulty*7f).coerceAtMost(145f) else 0f
            val start=x+gap-18f
            val width=(330f+random.nextFloat()*250f-difficulty*10f).coerceAtLeast(230f)
            val delta=(random.nextFloat()-.5f)*sh*.075f
            val y=(previousY+delta).coerceIn(sh*.62f,sh*.78f)
            platforms.add(Platform(start,y,width,sh*.4f))
            var coinX=start+65f
            while(coinX<start+width-25f) {
                if(random.nextFloat()<.42f) pickups.add(PickupItem(coinX,y-65f,Pickup.COIN))
                if(random.nextFloat()<.10f) pickups.add(PickupItem(coinX+15f,y-118f,Pickup.CRYSTAL))
                coinX+=92f
            }
            val chance=(.30f+difficulty*.14f).coerceAtMost(.68f)
            val aerialAmbush=endlessSegments>0 && endlessSegments%6==2
            if(random.nextFloat()<chance || aerialAmbush) {
                val kind=if(aerialAmbush) EnemyType.FLYING_SHOOTER else when(chapter) {
                    0 -> listOf(EnemyType.BLOB,EnemyType.WALKER,EnemyType.FLYER,EnemyType.FLYING_SHOOTER).random(random)
                    1 -> listOf(EnemyType.SCORPION,EnemyType.FLYING_SHOOTER).random(random)
                    2 -> listOf(EnemyType.GOLEM,EnemyType.FLYER,EnemyType.FLYING_SHOOTER).random(random)
                    3 -> listOf(EnemyType.DRONE,EnemyType.FLYING_SHOOTER).random(random)
                    else -> listOf(EnemyType.SENTINEL,EnemyType.FLYING_SHOOTER).random(random)
                }
                enemies.add(makeEnemy(start+width*.65f,y,if(random.nextBoolean()) 1f else -1f,kind))
                if(difficulty>1.8f && random.nextFloat()<.34f)
                    enemies.add(makeEnemy(start+width*.30f,y,if(random.nextBoolean()) 1f else -1f,kind))
            }
            x=start+width
            previousY=y
            endlessSegments++
        }
        worldWidth=x+420f
        platforms.removeAll { it.x+it.width<camera-1000f }
        pickups.removeAll { it.x<camera-500f || it.taken }
        enemies.removeAll { !it.alive || it.x<camera-700f }
        bullets.removeAll { it.x<camera-500f }
        enemyBullets.removeAll { it.x<camera-500f }
    }

    private fun update(dt: Float) {
        elapsed+=dt
        if(endlessMode) {
            endlessScoreRemainder+=80f*endlessDifficulty()*dt
            val earned=endlessScoreRemainder.toInt()
            if(earned>0) { score+=earned; endlessScoreRemainder-=earned }
        }
        val direction=if(endlessMode) 1f else (if(moveRight) 1f else 0f)-(if(moveLeft) 1f else 0f)
        if(endlessMode) facing=1f
        if(direction!=0f) {
            val targetSpeed=620f*direction
            vx += (targetSpeed-vx)*(18f*dt).coerceAtMost(1f)
            facing=direction
        } else {
            vx *= exp(-10f*dt)
            if(abs(vx)<8f) vx=0f
        }
        if(jumpQueued) jumpBuffer=0.28f
        jumpQueued=false
        jumpBuffer=(jumpBuffer-dt).coerceAtLeast(0f)
        if(jumpBuffer>0f && grounded) {
            vy=-900f; grounded=false; jumpBuffer=0f
            playSfx(ToneGenerator.TONE_PROP_BEEP2,65)
        }
        vy=(vy+1900f*dt).coerceAtMost(1150f)
        val wasGrounded=grounded
        val oldY=py
        val oldX=px
        val oldSupport=if(wasGrounded) platforms
            .filter { oldX+22f>it.x && oldX-22f<it.x+it.width }
            .minByOrNull { abs((oldY+17f)-it.y) } else null
        px=(px+vx*dt).coerceIn(0f,worldWidth-45f)
        py+=vy*dt
        grounded=false
        // Match collision to the visible boots, whose bottom is py+17.
        var landing: Platform?=null
        if(vy>=0f) {
            for(pl in platforms) {
                val crossedFromAbove=oldY+17f<=pl.y+8f && py+17f>=pl.y
                val overlaps=px+22f>pl.x && px-22f<pl.x+pl.width
                if(crossedFromAbove && overlaps && (landing==null || pl.y<landing!!.y)) landing=pl
            }
        }
        if(landing!=null) {
            py=landing!!.y-17f; vy=0f; grounded=true
        } else if(oldSupport!=null && vy>=0f) {
            // Sweep across adjacent platforms even if a frame crosses their narrow shared edge.
            val nextSupport=platforms.filter { px+24f>=it.x && px-24f<=it.x+it.width }.minByOrNull { abs(it.x-oldSupport.x) }
            if(nextSupport!=null) {
                val seamGap=when {
                    oldSupport.x+oldSupport.width<=nextSupport.x -> nextSupport.x-(oldSupport.x+oldSupport.width)
                    nextSupport.x+nextSupport.width<=oldSupport.x -> oldSupport.x-(nextSupport.x+nextSupport.width)
                    else -> 0f
                }
                if(seamGap<=24f && abs(nextSupport.y-oldSupport.y)<=48f) {
                    py=nextSupport.y-17f; vy=0f; grounded=true
                }
            }
        }
        if(grounded) { safeX=px; safeY=py }
        if(py>sh+100f) {
            // Falling into a pit always costs exactly one life, even during the post-hit blink window.
            lives--
            playSfx(ToneGenerator.TONE_PROP_NACK,150)
            if(lives<=0) {
                screen=Screen.OVER
                prefs.edit().putInt("coins",coins).putInt("endless_best",endlessBest).apply()
            } else {
                px=safeX; py=safeY; vx=0f; vy=0f; grounded=true
                jumpQueued=false; jumpBuffer=0f
                invulnerable=1.0f
            }
        }
        val hero=RectF(px-25f,py-76f,px+25f,py+17f)
        pickups.forEach { item ->
            if(!item.taken && RectF(item.x-20f,item.y-20f,item.x+20f,item.y+20f).intersect(hero)) {
                item.taken=true
                when(item.kind) {
                    Pickup.COIN -> { score+=10; if(random.nextFloat()<.55f) coins++; prefs.edit().putInt("coins",coins).putStringSet("owned_skins",ownedSkins.toSet()).apply(); playSfx(ToneGenerator.TONE_PROP_ACK,45); repeat(7){particles.add(Particle(item.x,item.y,random.nextFloat()*260-130f,-random.nextFloat()*260,0.45f,Color.YELLOW))} }
                    Pickup.CRYSTAL -> { crystals++; score+=25; missionMessage="بلور پاکسازی جمع شد!"; missionMessageTime=1.5f; playSfx(ToneGenerator.TONE_PROP_ACK,90); repeat(10){particles.add(Particle(item.x,item.y,random.nextFloat()*300-150f,-random.nextFloat()*300,0.55f,Color.CYAN))} }
                    Pickup.HEART -> { lives=(lives+1).coerceAtMost(5); playSfx(ToneGenerator.TONE_PROP_ACK,90) }
                    Pickup.SHIELD -> { shield=8f; playSfx(ToneGenerator.TONE_PROP_BEEP2,100) }
                }
            }
        }
        enemies.forEach { e ->
            if(e.alive) {
                val platform=platforms.firstOrNull { e.x>=it.x-2f && e.x<=it.x+it.width+2f && abs(it.y-e.y)<70f }
                if(platform!=null) {
                    val minX=platform.x+28f
                    val maxX=platform.x+platform.width-28f
                    val difficulty=if(endlessMode) endlessDifficulty() else 1f+(level/35f)
                    val chaseSpeed=when(e.type) {
                        EnemyType.WALKER, EnemyType.SCORPION -> 145f+level*7f
                        EnemyType.GOLEM -> 72f+level*5f
                        EnemyType.DRONE -> 165f+level*8f
                        EnemyType.SENTINEL -> 155f+level*9f
                        EnemyType.FOREST_BOSS, EnemyType.DESERT_BOSS, EnemyType.ICE_BOSS, EnemyType.CITY_BOSS, EnemyType.SKY_BOSS -> 62f+level*2f
                        else -> 100f+level*7f
                    }*difficulty
                    e.x=(e.x+e.direction*chaseSpeed*dt).coerceIn(minX,maxX)
                    if(e.x<=minX+1f || e.x>=maxX-1f) e.direction*=-1f
                    e.y=platform.y
                } else if(e.flying) {
                    val flySpeed=(145f+level*5f)*(if(endlessMode) endlessDifficulty() else 1f)
                    val nearby=platforms.minByOrNull { abs((it.x+it.width*.5f)-e.x) }
                    val patrolMin=nearby?.let { it.x+32f } ?: (e.x-180f)
                    val patrolMax=nearby?.let { it.x+it.width-32f } ?: (e.x+180f)
                    e.x=(e.x+e.direction*flySpeed*dt).coerceIn(patrolMin,patrolMax)
                    if(e.x<=patrolMin+1f || e.x>=patrolMax-1f) e.direction*=-1f
                    e.y=e.flightBaseY+sin(elapsed*3.2f+e.x*.012f)*26f
                } else {
                    e.direction*=-1f
                }

                // Desert, city and sky enemies fire aimed shots at the player.
                if(e.type==EnemyType.SCORPION || e.type==EnemyType.DRONE || e.type==EnemyType.SENTINEL || e.type==EnemyType.FLYING_SHOOTER || isBoss(e.type)) {
                    e.attackCooldown-=dt
                    if(e.attackCooldown<=0f && abs(px-e.x)<600f && abs(py-e.y)<260f) {
                        val dx=(px-e.x).coerceIn(-600f,600f)
                        val dy=(py-48f)-(e.y-38f)
                        val speed=when(e.type) {
                            EnemyType.SCORPION -> 330f+level*7f
                            EnemyType.DRONE -> 390f+level*8f
                            EnemyType.FLYING_SHOOTER -> 420f+level*8f
                            EnemyType.FOREST_BOSS -> 360f+level*6f
                            EnemyType.DESERT_BOSS -> 470f+level*7f
                            EnemyType.ICE_BOSS -> 320f+level*5f
                            EnemyType.CITY_BOSS -> 500f+level*7f
                            EnemyType.SKY_BOSS -> 430f+level*6f
                            else -> 440f+level*9f
                        }*(if(endlessMode) endlessDifficulty() else 1f)
                        val horizontal=if(dx>=0f) 1f else -1f
                        val vertical=(dy/dx.absoluteValue.coerceAtLeast(1f)*speed).coerceIn(-190f,190f)
                        val shotY=if(e.flying) e.y+8f else e.y-38f
                        enemyBullets.add(EnemyBullet(e.x,shotY,horizontal*speed,vertical))
                        if(isBoss(e.type)) {
                            val spread=when(e.type) {
                                EnemyType.FOREST_BOSS -> 85f
                                EnemyType.DESERT_BOSS -> 125f
                                EnemyType.ICE_BOSS -> 65f
                                EnemyType.CITY_BOSS -> 105f
                                else -> 145f
                            }
                            enemyBullets.add(EnemyBullet(e.x,shotY,horizontal*speed*.92f,(vertical-spread).coerceIn(-280f,280f)))
                            enemyBullets.add(EnemyBullet(e.x,shotY,horizontal*speed*.92f,(vertical+spread).coerceIn(-280f,280f)))
                        } else if(e.type==EnemyType.SENTINEL) enemyBullets.add(EnemyBullet(e.x,e.y-55f,horizontal*(speed*.88f),vertical-35f))
                        e.attackCooldown=when(e.type) {
                            EnemyType.FOREST_BOSS -> 1.75f
                            EnemyType.DESERT_BOSS -> 1.45f
                            EnemyType.ICE_BOSS -> 1.35f
                            EnemyType.CITY_BOSS -> 1.15f
                            EnemyType.SKY_BOSS -> 0.95f
                            EnemyType.SCORPION -> 2.2f
                            EnemyType.DRONE -> 1.65f
                            EnemyType.FLYING_SHOOTER -> 1.8f
                            else -> 1.35f
                        }/(if(endlessMode) endlessDifficulty().coerceAtMost(2.2f) else 1f)+random.nextFloat()*.45f
                    }
                }
                val enemyHitBox=when {
                    isBoss(e.type) && e.flying -> RectF(e.x-54f,e.y-44f,e.x+54f,e.y+44f)
                    isBoss(e.type) -> RectF(e.x-54f,e.y-88f,e.x+54f,e.y)
                    e.flying -> RectF(e.x-28f,e.y-27f,e.x+28f,e.y+27f)
                    else -> RectF(e.x-26f,e.y-50f,e.x+26f,e.y)
                }
                val enemyTop=if(e.flying) e.y-(if(isBoss(e.type)) 44f else 27f) else e.y-(if(isBoss(e.type)) 88f else 50f)
                if(hero.intersect(enemyHitBox)) {
                    if(vy>120f && py+17f<enemyTop+12f) {
                        defeatEnemy(e,30)
                        vy=-430f
                    } else if(invulnerable<=0f && shield<=0f) hurt()
                }
            }
        }
        enemyBullets.forEach { b ->
            b.x+=b.vx*dt
            b.y+=b.vy*dt
            b.life-=dt
            if(b.life>0f && RectF(b.x-9f,b.y-7f,b.x+9f,b.y+7f).intersect(hero) && invulnerable<=0f && shield<=0f) {
                hurt()
                b.life=0f
            }
        }
        enemyBullets.removeAll { it.life<=0f || it.x<camera-100f || it.x>camera+sw+100f || it.y< -50f || it.y>sh+50f }
        // Automatic short-range shots: the hero fires periodically when an enemy is ahead.
        shootCooldown=(shootCooldown-dt).coerceAtLeast(0f)
        val target=enemies.filter { enemy ->
            enemy.alive && (enemy.x-px)*facing in 0f..620f &&
                (isBoss(enemy.type) || abs((if(enemy.flying) enemy.y else enemy.y-48f)-(py-42f))<205f)
        }.minByOrNull { abs(it.x-px) }
        if(shootCooldown<=0f && target!=null) {
            bullets.add(Bullet(px+facing*34f,py-42f,facing*(900f+level*18f)))
            shootCooldown=if(isBoss(target.type)) 0.52f else 0.72f+random.nextFloat()*0.25f
            playSfx(ToneGenerator.TONE_PROP_BEEP,35)
        }
        bullets.forEach { b ->
            val oldBulletX=b.x
            b.x+=b.vx*dt
            b.life-=dt
            val shotPath=RectF(min(oldBulletX,b.x)-15f,b.y-10f,max(oldBulletX,b.x)+15f,b.y+10f)
            enemies.firstOrNull { enemy ->
                if(!enemy.alive) false else {
                    val hitBox=when {
                        isBoss(enemy.type) && enemy.flying -> RectF(enemy.x-78f,enemy.y-62f,enemy.x+78f,enemy.y+62f)
                        isBoss(enemy.type) -> RectF(enemy.x-78f,enemy.y-132f,enemy.x+78f,enemy.y+8f)
                        enemy.flying -> RectF(enemy.x-34f,enemy.y-30f,enemy.x+34f,enemy.y+30f)
                        else -> RectF(enemy.x-30f,enemy.y-54f,enemy.x+30f,enemy.y+4f)
                    }
                    RectF.intersects(shotPath,hitBox)
                }
            }?.let { hit ->
                defeatEnemy(hit,if(isBoss(hit.type)) 80 else 45)
                b.life=0f
            }
        }
        bullets.removeAll { it.life<=0f || it.x<camera-100f || it.x>camera+sw+700f }
        shield=(shield-dt).coerceAtLeast(0f); invulnerable=(invulnerable-dt).coerceAtLeast(0f)
        missionMessageTime=(missionMessageTime-dt).coerceAtLeast(0f)
        particles.forEach { it.x+=it.vx*dt; it.y+=it.vy*dt; it.vy+=600f*dt; it.life-=dt }
        particles.removeAll { it.life<=0f }
        camera=(px-sw*.35f).coerceIn(0f,(worldWidth-sw).coerceAtLeast(0f))
        if(endlessMode && px>=worldWidth-1900f) extendEndlessWorld()
        if(endlessMode && score>=orangeFlameUnlockScore && "12" !in ownedSkins) {
            ownedSkins.add("12")
            prefs.edit().putStringSet("owned_skins",ownedSkins.toSet()).apply()
            missionMessage="تبریک! اسکین کمیاب شعله نارنجی باز شد!"
            missionMessageTime=5f
        }
        if(endlessMode && score>=endlessSkinUnlockScore && "11" !in ownedSkins) {
            ownedSkins.add("11")
            prefs.edit().putStringSet("owned_skins",ownedSkins.toSet()).apply()
            missionMessage="تبریک! اسکین افسانه‌ای شبح آذرخش باز شد!"
            missionMessageTime=5f
        }
        if(endlessMode && score>endlessBest) {
            endlessBest=score
            prefs.edit().putInt("endless_best",endlessBest).apply()
        }
        if(!endlessMode && px>=worldWidth-120f && enemies.none { it.alive && isBoss(it.type) }) {
            score+=if(crystals>=targetCrystals) 500 else 100
            missionMessage=if(crystals>=targetCrystals) "ماموریت پاکسازی کامل شد! +۵۰۰" else "مرحله تمام شد؛ بلورهای بیشتری جمع کن!"
            best=max(best,score)
            val edit=prefs.edit().putInt("best",best).putInt("coins",coins)
                .putInt("unlocked",max(unlocked,min(25,level+1)))
            unlocked=max(unlocked,min(25,level+1))
            if(level==25) {
                campaignComplete=true
                ownedSkins.add("9")
                edit.putBoolean("campaign_complete",true).putStringSet("owned_skins",ownedSkins.toSet())
                missionMessage="تبریک! اسکین ویژه پادشاه باز شد!"
            }
            edit.apply()
            screen=Screen.WIN
        }
        if(!endlessMode && px>=worldWidth-120f && enemies.any { it.alive && isBoss(it.type) }) {
            px=(worldWidth-320f).coerceAtLeast(0f)
            vx=0f
            missionMessage="برای باز شدن خروجی، رئیس فصل را شکست بده!"
            missionMessageTime=2f
        }
        if(score>best) { best=score; prefs.edit().putInt("best",best).apply() }
    }

    private fun hurt() {
        if(invulnerable>0f || shield>0f) return
        lives--; invulnerable=1.8f; vy=-360f
        playSfx(ToneGenerator.TONE_PROP_NACK,150)
        if(lives<=0) { screen=Screen.OVER; prefs.edit().putInt("coins",coins).apply() }
    }

    private fun drawWorld(c: Canvas) {
        c.save(); c.translate(-camera,0f)
        // ground/platforms with grass, dirt layers and stones
        platforms.asSequence().filter { it.x+it.width>=camera-80f && it.x<=camera+sw+80f }.forEach { pl ->
            round(c,RectF(pl.x,pl.y,pl.x+pl.width,pl.y+pl.height),14f,ground[chapterIndex()])
            round(c,RectF(pl.x,pl.y,pl.x+pl.width,pl.y+18f),9f,platformTop[chapterIndex()])
            p.color=Color.argb(65,20,35,28)
            for(k in 0 until (pl.width/55f).toInt()) c.drawCircle(pl.x+22f+k*55f,pl.y+52f,5f,p)
        }
        // A finish flag exists only in campaign stages. Endless mode never draws a finish line.
        if(!endlessMode) {
            round(c,RectF(worldWidth-120f,sh*.28f,worldWidth-105f,sh*.73f),5f,Color.WHITE)
            val flag=Path(); flag.moveTo(worldWidth-105f,sh*.3f); flag.lineTo(worldWidth-18f,sh*.35f); flag.lineTo(worldWidth-105f,sh*.42f); flag.close(); p.color=Color.rgb(255,214,78); c.drawPath(flag,p)
            if(enemies.any { it.alive && isBoss(it.type) }) {
                p.color=Color.argb(195,255,92,91); c.drawRect(worldWidth-180f,sh*.25f,worldWidth-164f,sh*.78f,p)
                text(c,"قفل",worldWidth-172f,sh*.22f,16f,Color.WHITE)
            }
        }
        pickups.asSequence().filter{!it.taken && it.x>=camera-60f && it.x<=camera+sw+60f}.forEach { item ->
            val bob=sin(elapsed*4f+item.x*.03f)*6f
            when(item.kind) {
                Pickup.COIN -> { p.color=Color.rgb(255,197,47); c.drawCircle(item.x,item.y+bob,17f,p); p.color=Color.rgb(255,239,137); p.style=Paint.Style.STROKE; p.strokeWidth=4f; c.drawCircle(item.x,item.y+bob,11f,p); p.style=Paint.Style.FILL }
                Pickup.CRYSTAL -> { val path=Path(); path.moveTo(item.x,item.y-19f+bob); path.lineTo(item.x+14f,item.y+bob); path.lineTo(item.x,item.y+19f+bob); path.lineTo(item.x-14f,item.y+bob); path.close(); p.color=Color.CYAN; c.drawPath(path,p); p.color=Color.WHITE; p.style=Paint.Style.STROKE; p.strokeWidth=2f; c.drawPath(path,p); p.style=Paint.Style.FILL }
                Pickup.HEART -> { drawHeart(c,item.x,item.y+bob,20f) }
                Pickup.SHIELD -> { p.color=Color.rgb(65,218,248); p.style=Paint.Style.STROKE; p.strokeWidth=5f; c.drawCircle(item.x,item.y+bob,19f,p); p.style=Paint.Style.FILL; text(c,"✦",item.x,item.y+bob+7f,22f,Color.WHITE) }
            }
        }
        enemies.filter{it.alive && it.x>=camera-70f && it.x<=camera+sw+70f}.forEach { drawEnemy(c,it.x,it.y,it.type,it.flying,it.hp) }
        enemyBullets.filter{it.x>=camera-40f && it.x<=camera+sw+40f}.forEach { b ->
            p.color=Color.rgb(255,94,71)
            c.drawCircle(b.x,b.y,8f,p)
            p.color=Color.rgb(255,217,130)
            c.drawCircle(b.x-2f,b.y-2f,3f,p)
        }
        bullets.filter{it.x>=camera-40f && it.x<=camera+sw+40f}.forEach { b ->
            p.color=Color.rgb(255,236,105); c.drawRoundRect(b.x-13f,b.y-4f,b.x+13f,b.y+4f,4f,4f,p)
            p.color=Color.WHITE; c.drawCircle(b.x+if(b.vx>0) 7f else -7f,b.y,3f,p)
        }
        particles.filter{it.x>=camera-30f && it.x<=camera+sw+30f}.forEach { p.color=it.color; p.alpha=(255*(it.life/.55f).coerceIn(0f,1f)).toInt(); c.drawCircle(it.x,it.y,5f,p); p.alpha=255 }
        drawHero(c)
        c.restore()
    }

    private fun drawHero(c: Canvas) {
        val blink=invulnerable>0f && (elapsed*12f).toInt()%2==0
        if(blink) return
        val x=px; val y=py
        val accent=skinAccents[selectedSkin]
        if(shield>0f) { p.color=Color.argb(75,80,224,255); c.drawCircle(x,y-20f,55f,p); p.color=Color.CYAN; p.style=Paint.Style.STROKE; p.strokeWidth=3f; c.drawCircle(x,y-20f,55f,p); p.style=Paint.Style.FILL }
        // Original costume silhouettes: king cape, shield warrior, playful hair and ninja hood.
        when(selectedSkin) {
            9 -> {
                val cape=Path(); cape.moveTo(x-18f,y-42f); cape.lineTo(x-36f,y+13f); cape.lineTo(x+34f,y+13f); cape.lineTo(x+17f,y-42f); cape.close()
                p.color=Color.rgb(174,34,48); c.drawPath(cape,p)
            }
            6 -> {
                val shield=Path(); shield.moveTo(x-27f,y-42f); shield.lineTo(x-43f,y-30f); shield.lineTo(x-40f,y+2f); shield.lineTo(x-24f,y+12f); shield.lineTo(x-20f,y-18f); shield.close()
                p.color=Color.rgb(92,111,128); c.drawPath(shield,p)
            }
            11 -> {
                p.color=Color.argb(130,70,230,255); c.drawCircle(x,y-37f,42f,p)
                p.color=Color.rgb(85,242,255); p.style=Paint.Style.STROKE; p.strokeWidth=4f
                c.drawCircle(x,y-37f,42f,p); p.style=Paint.Style.FILL
                val spark=Path(); spark.moveTo(x+18f,y-88f); spark.lineTo(x+5f,y-56f); spark.lineTo(x+19f,y-56f); spark.lineTo(x-7f,y-21f); spark.lineTo(x-1f,y-49f); spark.lineTo(x-15f,y-49f); spark.close()
                p.color=Color.rgb(220,255,255); c.drawPath(spark,p)
            }
            5 -> {
                p.color=Color.rgb(49,171,78)
                c.drawOval(x-22f,y-79f,x-6f,y-52f,p); c.drawOval(x+6f,y-79f,x+22f,y-52f,p)
            }
            10 -> {
                p.color=Color.rgb(24,28,37); c.drawRoundRect(x-21f,y-58f,x+22f,y-42f,5f,5f,p)
            }
        }
        // Legs and boots.
        round(c,RectF(x-19f,y-5f,x-3f,y+14f),6f,Color.rgb(44,55,89)); round(c,RectF(x+4f,y-5f,x+20f,y+14f),6f,Color.rgb(44,55,89))
        round(c,RectF(x-23f,y+8f,x-1f,y+17f),5f,Color.rgb(31,35,51)); round(c,RectF(x+2f,y+8f,x+24f,y+17f),5f,Color.rgb(31,35,51))
        // Cape/hood sits behind the torso.
        round(c,RectF(x-25f,y-44f,x+24f,y+2f),11f,skinBodies[selectedSkin])
        round(c,RectF(x-30f,y-39f,x-22f,y-8f),4f,Color.rgb(255,190,75))
        // Generic original tunics; no real team badges, player likenesses or trademarked numbers.
        if(selectedSkin==7) {
            p.color=Color.rgb(12,28,76)
            c.drawRect(x-14f,y-39f,x-5f,y-4f,p); c.drawRect(x+5f,y-39f,x+14f,y-4f,p)
            p.color=Color.rgb(89,210,255)
            val emblem=Path(); emblem.moveTo(x,y-34f); emblem.lineTo(x+7f,y-22f); emblem.lineTo(x,y-10f); emblem.lineTo(x-7f,y-22f); emblem.close(); c.drawPath(emblem,p)
        } else if(selectedSkin==8) {
            p.color=Color.rgb(242,242,248); c.drawRect(x-12f,y-39f,x+12f,y-4f,p)
            p.color=Color.rgb(70,116,173); c.drawRect(x-4f,y-39f,x+4f,y-4f,p)
            p.color=Color.rgb(224,183,70); p.style=Paint.Style.STROKE; p.strokeWidth=2f
            c.drawRoundRect(x-25f,y-44f,x+24f,y+2f,11f,11f,p); p.style=Paint.Style.FILL
        } else if(selectedSkin==6) {
            // Warrior armor: bronze chest plate, shoulder guards and a diagonal sword.
            p.color=Color.rgb(211,166,82)
            val armor=Path(); armor.moveTo(x-15f,y-41f); armor.lineTo(x+15f,y-41f); armor.lineTo(x+21f,y-8f); armor.lineTo(x,y+1f); armor.lineTo(x-21f,y-8f); armor.close(); c.drawPath(armor,p)
            p.color=Color.rgb(75,91,111); c.drawCircle(x-23f,y-35f,9f,p); c.drawCircle(x+23f,y-35f,9f,p)
            p.color=Color.rgb(232,222,196); p.strokeWidth=5f; p.strokeCap=Paint.Cap.ROUND; c.drawLine(x+19f,y-34f,x+37f,y-69f,p); p.strokeWidth=1f; p.strokeCap=Paint.Cap.BUTT
            p.color=Color.rgb(120,72,37); c.drawLine(x+12f,y-31f,x+25f,y-25f,p)
        } else if(accent!=Color.TRANSPARENT) {
            p.color=accent; c.drawCircle(x,y-23f,6f,p)
        }
        // Face, balanced eyes and a friendly smile.
        p.color=Color.rgb(244,194,145); c.drawCircle(x,y-57f,19f,p)
        if(selectedSkin==5) {
            p.color=Color.rgb(49,171,78); c.drawOval(x-22f,y-76f,x+22f,y-67f,p)
        } else {
            round(c,RectF(x-23f,y-78f,x+23f,y-65f),7f,skinCaps[selectedSkin])
        }
        if(selectedSkin==9) {
            // Golden king crown.
            val crown=Path(); crown.moveTo(x-24f,y-74f); crown.lineTo(x-25f,y-94f); crown.lineTo(x-10f,y-83f); crown.lineTo(x,y-99f); crown.lineTo(x+10f,y-83f); crown.lineTo(x+25f,y-94f); crown.lineTo(x+24f,y-74f); crown.close()
            p.color=Color.rgb(255,211,66); c.drawPath(crown,p)
            p.color=Color.rgb(255,247,189); c.drawCircle(x,y-88f,3f,p)
        }
        if(selectedSkin==10) {
            p.color=Color.rgb(25,29,39); c.drawRoundRect(x-19f,y-58f,x+19f,y-45f,5f,5f,p)
        }
        p.color=Color.WHITE
        c.drawCircle(x-7f,y-61f,5f,p); c.drawCircle(x+7f,y-61f,5f,p)
        p.color=Color.rgb(25,35,48)
        c.drawCircle(x-6f+facing*2f,y-61f,2.4f,p); c.drawCircle(x+8f+facing*2f,y-61f,2.4f,p)
        // Friendly smile, kept consistent across all original costume designs.
        val smile=Path(); smile.moveTo(x-8f,y-49f); smile.quadTo(x,y-40f,x+9f,y-49f)
        p.color=Color.rgb(105,54,43)
        p.style=Paint.Style.STROKE; p.strokeWidth=2.5f
        c.drawPath(smile,p); p.style=Paint.Style.FILL
    }

    // Each chapter has its own enemy silhouette. Flying creatures are drawn around their airborne centre.
    private fun drawSkinPreview(c: Canvas, skinIndex: Int, centerX: Float, centerY: Float, scale: Float) {
        val oldSkin=selectedSkin
        val oldX=px; val oldY=py
        val oldShield=shield; val oldInvulnerable=invulnerable
        c.save()
        c.translate(centerX,centerY)
        c.scale(scale,scale)
        selectedSkin=skinIndex
        px=0f; py=0f; shield=0f; invulnerable=0f
        drawHero(c)
        c.restore()
        selectedSkin=oldSkin
        px=oldX; py=oldY; shield=oldShield; invulnerable=oldInvulnerable
    }

    private fun drawEnemy(c: Canvas,x:Float,y:Float,type:EnemyType,flying:Boolean=false,hp:Int=1) {
        if(isBoss(type)) {
            when(type) {
                EnemyType.FOREST_BOSS -> {
                    p.color=Color.rgb(75,105,53); c.drawRoundRect(x-48f,y-79f,x+48f,y,22f,22f,p)
                    p.color=Color.rgb(123,158,73); c.drawCircle(x,y-75f,35f,p)
                    p.color=Color.rgb(55,83,42); c.drawLine(x-39f,y-53f,x-62f,y-23f,p); c.drawLine(x+39f,y-53f,x+62f,y-23f,p)
                    p.color=Color.rgb(238,197,92); c.drawCircle(x-13f,y-78f,6f,p); c.drawCircle(x+13f,y-78f,6f,p)
                }
                EnemyType.DESERT_BOSS -> {
                    p.color=Color.rgb(163,73,30); c.drawOval(x-53f,y-48f,x+53f,y-4f,p)
                    p.color=Color.rgb(235,143,51); c.drawOval(x-37f,y-68f,x+37f,y-14f,p)
                    p.color=Color.rgb(72,43,33); c.drawLine(x+38f,y-35f,x+63f,y-82f,p); c.drawLine(x+63f,y-82f,x+54f,y-96f,p)
                    c.drawLine(x-37f,y-27f,x-61f,y-10f,p); c.drawLine(x+37f,y-27f,x+61f,y-10f,p)
                }
                EnemyType.ICE_BOSS -> {
                    p.color=Color.rgb(92,151,195); c.drawRoundRect(x-48f,y-91f,x+48f,y,12f,12f,p)
                    p.color=Color.rgb(205,241,255); val h1=Path(); h1.moveTo(x-34f,y-79f); h1.lineTo(x-53f,y-113f); h1.lineTo(x-13f,y-88f); h1.close(); c.drawPath(h1,p)
                    val h2=Path(); h2.moveTo(x+34f,y-79f); h2.lineTo(x+53f,y-113f); h2.lineTo(x+13f,y-88f); h2.close(); c.drawPath(h2,p)
                }
                EnemyType.CITY_BOSS -> {
                    p.color=Color.rgb(66,81,104); c.drawRoundRect(x-50f,y-83f,x+50f,y-3f,9f,9f,p)
                    p.color=Color.rgb(90,235,213); c.drawRoundRect(x-27f,y-69f,x+27f,y-42f,8f,8f,p)
                    p.color=Color.rgb(190,205,225); c.drawRect(x-64f,y-58f,x-50f,y-18f,p); c.drawRect(x+50f,y-58f,x+64f,y-18f,p)
                }
                EnemyType.SKY_BOSS -> {
                    val wings=Path(); wings.moveTo(x-22f,y-10f); wings.lineTo(x-75f,y-55f); wings.lineTo(x-54f,y+26f); wings.close(); p.color=Color.rgb(137,112,205); c.drawPath(wings,p)
                    val wing2=Path(); wing2.moveTo(x+22f,y-10f); wing2.lineTo(x+75f,y-55f); wing2.lineTo(x+54f,y+26f); wing2.close(); c.drawPath(wing2,p)
                    p.color=Color.rgb(91,74,163); c.drawCircle(x,y,43f,p)
                    p.color=Color.rgb(255,224,132); c.drawCircle(x,y,17f,p)
                }
                else -> Unit
            }
            p.color=Color.WHITE; c.drawCircle(x-13f,y-52f,6f,p); c.drawCircle(x+13f,y-52f,6f,p)
            p.color=Color.rgb(22,31,44); c.drawCircle(x-12f,y-52f,2.6f,p); c.drawCircle(x+14f,y-52f,2.6f,p)
            round(c,RectF(x-46f,y-126f,x+46f,y-114f),5f,Color.rgb(58,35,44))
            val maxBossHp=8+chapterIndex()*2
            val visibleBossHp=ceil(hp.toFloat()/maxBossHp*5f).toInt()
            for(i in 0 until 5) round(c,RectF(x-44f+i*18f,y-124f,x-30f+i*18f,y-116f),3f,if(i<visibleBossHp) Color.rgb(255,83,98) else Color.rgb(92,92,103))
            text(c,"$hp",x,y-132f,12f,Color.WHITE)
            return
        }
        if(flying) {
            val wingSwing=sin(elapsed*14f+x*.02f)*12f
            p.color=if(type==EnemyType.FLYING_SHOOTER) Color.rgb(190,74,102) else Color.rgb(103,83,166)
            val wings=Path(); wings.moveTo(x-10f,y-3f); wings.lineTo(x-48f,y-25f-wingSwing); wings.lineTo(x-35f,y+14f); wings.close(); c.drawPath(wings,p)
            val wings2=Path(); wings2.moveTo(x+10f,y-3f); wings2.lineTo(x+48f,y-25f-wingSwing); wings2.lineTo(x+35f,y+14f); wings2.close(); c.drawPath(wings2,p)
            p.color=if(type==EnemyType.FLYING_SHOOTER) Color.rgb(166,58,77) else Color.rgb(76,118,164)
            c.drawOval(x-25f,y-19f,x+25f,y+20f,p)
            p.color=Color.WHITE; c.drawCircle(x-8f,y-5f,6f,p); c.drawCircle(x+8f,y-5f,6f,p)
            p.color=Color.rgb(25,34,48); c.drawCircle(x-7f,y-5f,2.5f,p); c.drawCircle(x+9f,y-5f,2.5f,p)
            if(type==EnemyType.FLYING_SHOOTER) { p.color=Color.rgb(255,124,80); c.drawCircle(x,y+15f,6f,p) }
            return
        }
        when(type) {
            EnemyType.BLOB -> {
                p.color=Color.rgb(91,68,58); c.drawOval(x-26f,y-38f,x+26f,y-1f,p)
                p.color=Color.rgb(190,104,75); c.drawOval(x-22f,y-44f,x+22f,y-8f,p)
                p.color=Color.WHITE; c.drawCircle(x-9f,y-28f,6f,p); c.drawCircle(x+9f,y-28f,6f,p)
                p.color=Color.rgb(28,38,51); c.drawCircle(x-8f,y-28f,2.5f,p); c.drawCircle(x+10f,y-28f,2.5f,p)
            }
            EnemyType.WALKER -> {
                p.color=Color.rgb(86,50,45); c.drawRoundRect(x-23f,y-43f,x+23f,y-7f,10f,10f,p)
                p.color=Color.rgb(255,174,73); c.drawCircle(x,y-44f,15f,p)
                p.color=Color.WHITE; c.drawCircle(x-7f,y-46f,5f,p); c.drawCircle(x+7f,y-46f,5f,p)
                p.color=Color.rgb(30,35,45); c.drawCircle(x-7f,y-46f,2f,p); c.drawCircle(x+7f,y-46f,2f,p)
                p.color=Color.rgb(45,40,42); c.drawRect(x-15f,y-8f,x-8f,y,p); c.drawRect(x+8f,y-8f,x+15f,y,p)
            }
            EnemyType.SCORPION -> {
                p.color=Color.rgb(174,74,35); c.drawRoundRect(x-28f,y-30f,x+28f,y-5f,12f,12f,p)
                p.color=Color.rgb(255,177,70); c.drawCircle(x-13f,y-29f,7f,p); c.drawCircle(x+13f,y-29f,7f,p)
                p.color=Color.rgb(64,39,35); c.drawLine(x+18f,y-21f,x+36f,y-47f,p); c.drawLine(x+36f,y-47f,x+45f,y-38f,p)
                p.color=Color.WHITE; c.drawCircle(x-9f,y-22f,4f,p); c.drawCircle(x+9f,y-22f,4f,p)
            }
            EnemyType.GOLEM -> {
                p.color=Color.rgb(85,145,185); c.drawRoundRect(x-28f,y-51f,x+28f,y-2f,8f,8f,p)
                p.color=Color.rgb(181,226,250); val horn=Path(); horn.moveTo(x-23f,y-45f); horn.lineTo(x-34f,y-62f); horn.lineTo(x-10f,y-49f); horn.close(); c.drawPath(horn,p)
                val horn2=Path(); horn2.moveTo(x+23f,y-45f); horn2.lineTo(x+34f,y-62f); horn2.lineTo(x+10f,y-49f); horn2.close(); c.drawPath(horn2,p)
                p.color=Color.rgb(255,231,124); c.drawCircle(x-10f,y-34f,4f,p); c.drawCircle(x+10f,y-34f,4f,p)
                p.color=Color.rgb(40,78,112); c.drawRect(x-18f,y-3f,x-7f,y,p); c.drawRect(x+7f,y-3f,x+18f,y,p)
            }
            EnemyType.DRONE -> {
                p.color=Color.rgb(66,83,104); c.drawRoundRect(x-28f,y-44f,x+28f,y-13f,14f,14f,p)
                p.color=Color.rgb(107,231,198); c.drawCircle(x,y-29f,11f,p)
                p.color=Color.rgb(41,52,68); c.drawLine(x-35f,y-48f,x+35f,y-48f,p)
                c.drawCircle(x-35f,y-48f,8f,p); c.drawCircle(x+35f,y-48f,8f,p)
                p.color=Color.rgb(245,112,92); c.drawCircle(x,y-9f,5f,p)
                p.color=Color.rgb(50,60,78); c.drawRect(x-19f,y-14f,x-12f,y,p); c.drawRect(x+12f,y-14f,x+19f,y,p)
            }
            EnemyType.SENTINEL -> {
                val body=Path(); body.moveTo(x,y-61f); body.lineTo(x+28f,y-18f); body.lineTo(x+17f,y-3f); body.lineTo(x-17f,y-3f); body.lineTo(x-28f,y-18f); body.close()
                p.color=Color.rgb(132,84,190); c.drawPath(body,p)
                val wing=Path(); wing.moveTo(x-13f,y-28f); wing.lineTo(x-48f,y-44f); wing.lineTo(x-34f,y-7f); wing.close(); c.drawPath(wing,p)
                val wing2=Path(); wing2.moveTo(x+13f,y-28f); wing2.lineTo(x+48f,y-44f); wing2.lineTo(x+34f,y-7f); wing2.close(); c.drawPath(wing2,p)
                p.color=Color.rgb(255,231,128); c.drawCircle(x,y-30f,6f,p)
                p.color=Color.rgb(42,34,65); c.drawRect(x-11f,y-4f,x-5f,y,p); c.drawRect(x+5f,y-4f,x+11f,y,p)
            }
            EnemyType.FLYER, EnemyType.FLYING_SHOOTER -> Unit
            else -> Unit // Chapter bosses are drawn in the dedicated branch above.
        }
    }
    private fun drawHeart(c:Canvas,x:Float,y:Float,size:Float) {
        val path=Path(); path.moveTo(x,y+size*.7f); path.cubicTo(x-size*1.5f,y-size*.2f,x-size*.8f,y-size,x,y-size*.35f); path.cubicTo(x+size*.8f,y-size,x+size*1.5f,y-size*.2f,x,y+size*.7f); p.color=Color.rgb(255,82,111); c.drawPath(path,p)
    }

    private fun drawHud(c:Canvas) {
        round(c,RectF(12f,10f,sw*.34f,72f),18f,Color.argb(195,12,30,51))
        text(c,if(endlessMode) "بی‌پایان • $score" else "مرحله $level • $score",sw*.175f,49f,21f)
        text(c,if(endlessMode) "رکورد: $endlessBest" else "بلور: $crystals/$targetCrystals",sw*.49f,48f,19f,Color.CYAN)
        if(!endlessMode) drawMiniMap(c)
        if(missionMessageTime>0f) text(c,missionMessage,sw*.5f,sh*.17f,20f,Color.rgb(190,255,225))
        text(c,"● ".repeat(lives),sw*.78f,49f,23f,Color.rgb(255,95,117))
        val pause=RectF(sw*.91f,10f,sw-10f,72f)
        round(c,pause,17f,Color.argb(205,12,30,51))
        text(c,"Ⅱ",pause.centerX(),51f,27f)
        buttons["pause"]=pause
    }

    private fun drawMiniMap(c:Canvas) {
        val left=sw*.24f
        val right=sw*.76f
        val top=82f
        val bottom=100f
        round(c,RectF(left-8f,top-8f,right+8f,bottom+8f),10f,Color.argb(150,8,24,42))
        val mid=(top+bottom)*.5f
        p.color=Color.argb(170,205,225,230); p.strokeWidth=3f; p.strokeCap=Paint.Cap.ROUND
        c.drawLine(left,mid,right,mid,p)
        platforms.forEach { pl ->
            val x1=left+(pl.x/worldWidth)*(right-left)
            val x2=left+((pl.x+pl.width)/worldWidth)*(right-left)
            p.color=Color.rgb(106,211,154); p.strokeWidth=4f
            c.drawLine(x1,mid,x2.coerceAtMost(right),mid,p)
        }
        val boss=enemies.firstOrNull { it.alive && isBoss(it.type) }
        if(boss!=null) {
            val bx=left+(boss.x/worldWidth)*(right-left)
            p.color=Color.rgb(255,104,91); p.strokeWidth=6f
            c.drawPoint(bx,mid,p)
        }
        val playerX=left+(px/worldWidth)*(right-left)
        p.color=Color.YELLOW; p.strokeWidth=9f; c.drawPoint(playerX,mid,p)
        p.color=Color.WHITE; p.strokeWidth=1f
    }

    private fun drawControls(c:Canvas) {
        // Controls use dp-based sizing so they remain finger-friendly on high-density phones.
        val d=resources.displayMetrics.density.coerceAtLeast(1f)
        val margin=14f*d
        val gap=10f*d
        val buttonW=88f*d
        val buttonH=82f*d
        val y=sh-margin-buttonH
        val left=RectF(margin,y,margin+buttonW,y+buttonH)
        val right=RectF(margin+buttonW+gap,y,margin+buttonW*2f+gap,y+buttonH)
        val jumpW=126f*d
        val jumpH=102f*d
        val jump=RectF(sw-margin-jumpW,sh-margin-jumpH,sw-margin,sh-margin)
        buttons["left"]=left
        buttons["right"]=right
        buttons["jump"]=jump
        round(c,left,19f*d,Color.argb(155,20,45,66))
        round(c,right,19f*d,Color.argb(155,20,45,66))
        round(c,jump,25f*d,Color.argb(210,24,164,119))
        text(c,"◀",left.centerX(),left.centerY()+12f*d,34f*d,Color.WHITE)
        text(c,"▶",right.centerX(),right.centerY()+12f*d,34f*d,Color.WHITE)
        text(c,"پرش",jump.centerX(),jump.centerY()+9f*d,25f*d,Color.WHITE)
    }

    private fun drawMenu(c:Canvas) {
        // Compact settings panel in the upper-left corner.
        val settings = RectF(sw*.02f, sh*.035f, sw*.235f, sh*.235f)
        round(c, settings, 16f, Color.argb(205, 9, 32, 54))
        text(c, "تنظیم صدا", settings.centerX(), sh*.078f, 16f, Color.rgb(170,245,255))
        val music = RectF(sw*.035f, sh*.095f, sw*.22f, sh*.15f)
        round(c, music, 9f, Color.argb(225,35,86,111))
        val volumeLabel = arrayOf("خاموش", "کم", "متوسط", "زیاد")[musicVolumeLevel]
        text(c, "موسیقی: $volumeLabel", music.centerX(), music.centerY()+5f, 14f)
        buttons["musicVolume"] = music
        val effects = RectF(sw*.035f, sh*.165f, sw*.22f, sh*.22f)
        round(c, effects, 9f, Color.argb(225,35,86,111))
        text(c, "افکت‌ها: "+if(soundEffectsEnabled) "روشن" else "خاموش", effects.centerX(), effects.centerY()+5f, 14f)
        buttons["soundEffects"] = effects

        // Player stats panel in the upper-right corner.
        val stats = RectF(sw*.765f, sh*.035f, sw*.98f, sh*.235f)
        round(c, stats, 16f, Color.argb(205, 9, 32, 54))
        text(c, "آمار بازیکن", stats.centerX(), sh*.078f, 16f, Color.rgb(255,224,145))
        text(c, "رکورد بی‌پایان: $endlessBest", stats.centerX(), sh*.12f, 13f)
        text(c, "رکورد داستان: $best", stats.centerX(), sh*.16f, 13f)
        text(c, "سکه: $coins   •   مراحل باز: $unlocked/25", stats.centerX(), sh*.20f, 12f)

        text(c,"آخرین نگهبان",sw/2f,sh*.16f,48f,Color.rgb(160,255,207))
        text(c,"ماجراجویی در پنج جهان",sw/2f,sh*.26f,24f)
        val b=RectF(sw*.29f,sh*.32f,sw*.71f,sh*.43f); round(c,b,22f,Color.rgb(34,190,137)); text(c,"شروع داستان",sw/2f,sh*.395f,26f,Color.rgb(8,48,48)); buttons["start"]=b
        val l=RectF(sw*.29f,sh*.45f,sw*.71f,sh*.56f); round(c,l,22f,Color.argb(220,255,255,255)); text(c,"انتخاب فصل‌ها",sw/2f,sh*.525f,25f,Color.rgb(20,54,75)); buttons["levels"]=l
        val endless=RectF(sw*.29f,sh*.58f,sw*.71f,sh*.69f); round(c,endless,22f,Color.rgb(80,151,225)); text(c,"حالت بی‌پایان",sw/2f,sh*.655f,26f,Color.WHITE); buttons["endless"]=endless
        val shop=RectF(sw*.29f,sh*.71f,sw*.71f,sh*.82f); round(c,shop,22f,Color.rgb(244,190,70)); text(c,"فروشگاه اسکین",sw/2f,sh*.785f,25f,Color.rgb(54,39,12)); buttons["shop"]=shop
        text(c,"شعله نارنجی: ۲۵٬۰۰۰  •  شبح آذرخش: ۷۰٬۰۰۰ امتیاز",sw/2f,sh*.88f,16f,Color.rgb(150,240,255))
        text(c,"رکورد بی‌پایان: $endlessBest   •   سکه‌ها: $coins",sw/2f,sh*.945f,19f)
    }

    private fun drawShop(c:Canvas) {
        text(c,"فروشگاه اسکین",sw/2f,sh*.10f,35f)
        text(c,"سکه‌ها: $coins",sw/2f,sh*.18f,20f,Color.rgb(255,224,123))
        for(i in skinNames.indices) {
            val col=i%5
            val row=i/5
            val left=sw*.025f+col*sw*.195f
            val top=sh*.22f+row*sh*.215f
            val rect=RectF(left,top,left+sw*.18f,top+sh*.195f)
            val owned=i.toString() in ownedSkins || (i==9 && campaignComplete)
            val selected=i==selectedSkin
            round(c,rect,14f,if(selected) Color.rgb(36,105,87) else Color.argb(205,17,45,68))
            // Preview uses the exact same drawing routine as the in-game character.
            drawSkinPreview(c,i,rect.centerX(),top+sh*.095f,.72f)
            text(c,skinNames[i],rect.centerX(),top+sh*.145f,17f)
            val status=when {
                selected -> "انتخاب شده"
                i==9 && !campaignComplete -> "پایان ۲۵ مرحله"
                i==12 && "12" !in ownedSkins -> "بی‌پایان: ۲۵٬۰۰۰ امتیاز"
                i==11 && "11" !in ownedSkins -> "بی‌پایان: ۷۰٬۰۰۰ امتیاز"
                owned -> "انتخاب اسکین"
                else -> if(skinPrices[i]>0) "قیمت: "+skinPrices[i]+" سکه" else "رایگان"
            }
            text(c,status,rect.centerX(),rect.bottom-8f,14f,if(owned) Color.rgb(158,255,202) else Color.rgb(255,220,122))
            buttons["skin$i"]=rect
        }
        val back=RectF(sw*.42f,sh*.91f,sw*.58f,sh*.985f)
        round(c,back,14f,Color.WHITE); text(c,"بازگشت",sw/2f,sh*.965f,17f,Color.DKGRAY); buttons["shopBack"]=back
        if(missionMessageTime>0f) text(c,missionMessage,sw*.5f,sh*.89f,14f,Color.rgb(255,230,150))
    }

    private fun drawLevels(c:Canvas) {
        text(c,"انتخاب فصل و مرحله",sw/2f,sh*.10f,31f)
        for(chapter in 0..4) {
            val x=sw*.025f+chapter*sw*.19f
            val center=x+sw*.085f
            text(c,"فصل "+(chapter+1),center,sh*.19f,18f,Color.rgb(255,231,153))
            text(c,chapterNames[chapter],center,sh*.23f,13f,Color.WHITE)
            for(part in 0..4) {
                val stage=chapter*5+part+1
                val top=sh*.29f+part*sh*.115f
                val rect=RectF(x,top,x+sw*.17f,top+sh*.095f)
                val open=stage<=unlocked
                round(c,rect,12f,if(open) ground[chapter] else Color.DKGRAY)
                text(c,"مرحله "+stage,rect.centerX(),rect.centerY()-3f,15f)
                text(c,if(open) levelNames[stage-1] else "قفل",rect.centerX(),rect.bottom-7f,11f)
                buttons["level"+stage]=rect
            }
        }
        val back=RectF(sw*.42f,sh*.90f,sw*.58f,sh*.98f)
        round(c,back,16f,Color.WHITE); text(c,"بازگشت",sw/2f,sh*.955f,18f,Color.DKGRAY); buttons["back"]=back
    }

    private fun drawOverlay(c:Canvas,title:String,primary:String,secondary:String) {
        p.color=Color.argb(185,4,15,32); c.drawRect(0f,0f,sw,sh,p)
        round(c,RectF(sw*.24f,sh*.2f,sw*.76f,sh*.83f),30f,Color.rgb(17,44,65))
        text(c,title,sw/2f,sh*.34f,35f)
        text(c,if(endlessMode) "امتیاز: $score   رکورد بی‌پایان: $endlessBest" else "امتیاز: $score     رکورد: $best",sw/2f,sh*.43f,if(endlessMode) 18f else 21f)
        if(title=="مرحله کامل شد!" && level==25 && campaignComplete)
            text(c,"اسکین ویژه پادشاه باز شد!",sw/2f,sh*.49f,17f,Color.rgb(255,218,91))
        val a=RectF(sw*.31f,sh*.52f,sw*.69f,sh*.63f); round(c,a,20f,Color.rgb(44,197,145)); text(c,primary,sw/2f,sh*.59f,23f,Color.rgb(10,45,42)); buttons["primary"]=a
        val b=RectF(sw*.31f,sh*.67f,sw*.69f,sh*.77f); round(c,b,20f,Color.WHITE); text(c,secondary,sw/2f,sh*.735f,20f,Color.rgb(20,45,65)); buttons["secondary"]=b
    }

    private fun hit(name:String,x:Float,y:Float)=buttons[name]?.contains(x,y)==true

    override fun onTouchEvent(e:MotionEvent):Boolean {
        val actionIndex=e.actionIndex.coerceIn(0,(e.pointerCount-1).coerceAtLeast(0))
        val x=e.getX(actionIndex); val y=e.getY(actionIndex)
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if(screen==Screen.PLAY) {
                    if(hit("pause",x,y)) { screen=Screen.PAUSE; moveLeft=false; moveRight=false; invalidate(); return true }
                    if(hit("left",x,y)) moveLeft=true
                    if(hit("right",x,y)) moveRight=true
                    if(hit("jump",x,y) || (endlessMode && x>sw*.52f && y>sh*.48f)) jumpQueued=true
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> if(screen==Screen.PLAY) {
                moveLeft=false; moveRight=false
                for(i in 0 until e.pointerCount) {
                    val tx=e.getX(i); val ty=e.getY(i)
                    if(buttons["left"]?.contains(tx,ty)==true) moveLeft=true
                    if(buttons["right"]?.contains(tx,ty)==true) moveRight=true
                    if(buttons["jump"]?.contains(tx,ty)==true || (endlessMode && tx>sw*.52f && ty>sh*.48f)) jumpQueued=true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                if(screen==Screen.PLAY) {
                    moveLeft=false; moveRight=false
                    if(e.actionMasked==MotionEvent.ACTION_POINTER_UP) {
                        for(i in 0 until e.pointerCount) if(i!=e.actionIndex) {
                            val tx=e.getX(i); val ty=e.getY(i)
                            if(buttons["left"]?.contains(tx,ty)==true) moveLeft=true
                            if(buttons["right"]?.contains(tx,ty)==true) moveRight=true
                        }
                    }
                    return true
                }
                when(screen) {
                    Screen.MENU -> if(hit("musicVolume",x,y)) cycleMusicVolume() else if(hit("soundEffects",x,y)) toggleSoundEffects() else if(hit("start",x,y)) startGame(1) else if(hit("levels",x,y)) screen=Screen.LEVELS else if(hit("endless",x,y)) startEndless() else if(hit("shop",x,y)) screen=Screen.SHOP
                    Screen.LEVELS -> {
                        if(hit("back",x,y)) screen=Screen.MENU
                        else for(i in 1..25) if(hit("level$i",x,y) && i<=unlocked) startGame(i)
                    }
                    Screen.SHOP -> {
                        if(hit("shopBack",x,y)) screen=Screen.MENU
                        else for(i in skinNames.indices) if(hit("skin$i",x,y)) buyOrSelectSkin(i)
                    }
                    Screen.PAUSE -> if(hit("primary",x,y)) { screen=Screen.PLAY; lastFrame=SystemClock.elapsedRealtime() } else if(hit("secondary",x,y)) screen=Screen.MENU
                    Screen.WIN -> if(hit("primary",x,y)) { if(level<25) startGame(level+1) else screen=Screen.LEVELS } else if(hit("secondary",x,y)) { endlessMode=false; screen=Screen.LEVELS }
                    Screen.OVER -> if(hit("primary",x,y)) { if(endlessMode) startEndless() else startGame(level) } else if(hit("secondary",x,y)) { endlessMode=false; screen=Screen.MENU }
                    else -> Unit
                }
                invalidate(); return true
            }
        }
        return true
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); stopMusic(); tone.release() }
}
