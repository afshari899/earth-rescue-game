package com.earthrescue.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

class EarthRescueView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val prefs = context.getSharedPreferences("earth_rescue", Context.MODE_PRIVATE)
    private enum class Mode { MENU, PLAY, PAUSE, OVER }
    private enum class Type { ENERGY, TRASH, SHIELD }
    private data class Item(var x: Float, var y: Float, val r: Float, val speed: Float, val type: Type)
    private val items = mutableListOf<Item>()
    private var mode = Mode.MENU
    private var w = 1f
    private var h = 1f
    private var hero = 0f
    private var target = 0f
    private var score = 0
    private var best = prefs.getInt("best", 0)
    private var lives = 3
    private var shieldUntil = 0L
    private var last = 0L
    private var spawn = 0f
    private val rng = Random(System.currentTimeMillis())
    private val mainButton = RectF()
    private val secondButton = RectF()
    private val pauseButton = RectF()

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        w = width.toFloat().coerceAtLeast(1f); h = height.toFloat().coerceAtLeast(1f)
        drawScene(c)
        val now = System.currentTimeMillis()
        if (mode == Mode.PLAY) {
            val dt = if (last == 0L) .016f else ((now-last)/1000f).coerceIn(0f,.04f)
            tick(dt, now); last=now; postInvalidateDelayed(16)
        } else last=0L
        when(mode) {
            Mode.MENU -> drawMenu(c)
            Mode.PLAY -> drawHud(c)
            Mode.PAUSE -> drawDialog(c,"بازی متوقف شد","ادامه بازی","منوی اصلی")
            Mode.OVER -> drawDialog(c,"پایان بازی!","شروع دوباره","منوی اصلی")
        }
    }

    private fun drawScene(c: Canvas) {
        c.drawColor(Color.rgb(9,25,46))
        paint.color=Color.rgb(19,61,79); c.drawCircle(w*.12f,h*.12f,w*.27f,paint); c.drawCircle(w*.91f,h*.24f,w*.35f,paint)
        paint.color=Color.rgb(15,91,76); c.drawOval(-w*.2f,h*.69f,w*.58f,h*.93f,paint)
        paint.color=Color.rgb(19,119,78); c.drawOval(w*.34f,h*.73f,w*1.2f,h*.98f,paint)
        paint.color=Color.rgb(8,62,52); c.drawRect(0f,h*.86f,w,h,paint)
        paint.color=Color.rgb(173,226,217)
        for(i in 0..22) c.drawCircle((i*89%w.toInt()).toFloat(),(i*131%(h*.55f).toInt()).toFloat(),2f,paint)
        items.forEach { item ->
            when(item.type) {
                Type.ENERGY -> { paint.color=Color.rgb(70,239,188); c.drawCircle(item.x,item.y,item.r,paint); paint.color=Color.WHITE; c.drawCircle(item.x-item.r*.25f,item.y-item.r*.3f,item.r*.2f,paint) }
                Type.TRASH -> { paint.color=Color.rgb(239,100,78); c.drawRoundRect(item.x-item.r,item.y-item.r*.8f,item.x+item.r,item.y+item.r*.8f,7f,7f,paint) }
                Type.SHIELD -> { paint.color=Color.rgb(255,207,75); c.drawCircle(item.x,item.y,item.r,paint); paint.color=Color.DKGRAY; paint.textAlign=Paint.Align.CENTER; paint.textSize=item.r*1.4f; c.drawText("+",item.x,item.y+item.r*.45f,paint) }
            }
        }
        drawHero(c)
    }

    private fun drawHero(c: Canvas) {
        val x=if(hero==0f) w/2f else hero; val y=h*.79f
        if(System.currentTimeMillis()<shieldUntil) { paint.style=Paint.Style.STROKE; paint.strokeWidth=5f; paint.color=Color.YELLOW; c.drawCircle(x,y-25f,w*.075f,paint); paint.style=Paint.Style.FILL }
        paint.color=Color.rgb(54,207,164); c.drawRoundRect(x-w*.045f,y-49f,x+w*.045f,y+14f,16f,16f,paint)
        paint.color=Color.rgb(238,190,139); c.drawCircle(x,y-62f,w*.036f,paint)
        paint.color=Color.rgb(35,47,63); c.drawRoundRect(x-w*.055f,y-83f,x+w*.055f,y-68f,8f,8f,paint)
        paint.color=Color.rgb(255,211,91); c.drawRoundRect(x-w*.05f,y+7f,x-w*.006f,y+24f,5f,5f,paint); c.drawRoundRect(x+w*.006f,y+7f,x+w*.05f,y+24f,5f,5f,paint)
        paint.color=Color.WHITE; c.drawCircle(x+w*.012f,y-64f,3f,paint)
    }

    private fun tick(dt: Float, now: Long) {
        val level=score/12
        target=target.coerceIn(w*.06f,w*.94f); hero+=(target-hero)*min(1f,dt*12f)
        spawn+=dt
        if(spawn>max(.34f,1f-level*.06f)) {
            spawn=0f
            val type=when(rng.nextInt(10)){in 0..5->Type.ENERGY;in 6..8->Type.TRASH;else->Type.SHIELD}
            items.add(Item(w*(.08f+rng.nextFloat()*.84f),-30f,w*.027f,h*(.27f+level*.035f),type))
        }
        val it=items.iterator()
        while(it.hasNext()) {
            val d=it.next(); d.y+=d.speed*dt
            if(abs(d.x-hero)<d.r+w*.045f && abs(d.y-h*.79f)<d.r+35f) {
                when(d.type) {
                    Type.ENERGY -> score++
                    Type.SHIELD -> shieldUntil=now+6500L
                    Type.TRASH -> if(now>shieldUntil) { lives--; if(lives<=0) finish() }
                }
                it.remove()
            } else if(d.y>h+40f) it.remove()
        }
        if(score>best) { best=score; prefs.edit().putInt("best",best).apply() }
    }

    private fun finish() { mode=Mode.OVER; last=0L }
    private fun drawHud(c:Canvas) {
        paint.color=Color.WHITE; paint.textSize=w*.045f; paint.textAlign=Paint.Align.LEFT; c.drawText("ENERGY  $score",w*.06f,h*.07f,paint)
        paint.textAlign=Paint.Align.RIGHT; c.drawText("♥ ".repeat(lives),w*.94f,h*.07f,paint)
        pauseButton.set(w*.83f,h*.09f,w*.96f,h*.15f); paint.color=Color.WHITE; c.drawRoundRect(pauseButton,15f,15f,paint)
        paint.color=Color.DKGRAY; paint.textAlign=Paint.Align.CENTER; paint.textSize=w*.04f; c.drawText("Ⅱ",pauseButton.centerX(),pauseButton.centerY()+w*.014f,paint)
    }

    private fun drawMenu(c:Canvas) {
        drawPanel(c); paint.textAlign=Paint.Align.CENTER; paint.color=Color.rgb(103,242,196); paint.textSize=w*.105f
        c.drawText("EARTH",w/2f,h*.26f,paint); c.drawText("RESCUE",w/2f,h*.37f,paint)
        paint.color=Color.WHITE; paint.textSize=w*.043f; c.drawText("قهرمان زمین باش!",w/2f,h*.45f,paint)
        paint.textSize=w*.036f; c.drawText("انرژی‌ها را جمع کن؛ از زباله‌ها دوری کن",w/2f,h*.51f,paint)
        mainButton.set(w*.18f,h*.59f,w*.82f,h*.69f); drawButton(c,mainButton,"شروع بازی")
        paint.color=Color.WHITE; paint.textSize=w*.038f; c.drawText("بهترین رکورد: $best",w/2f,h*.77f,paint)
        c.drawText("برای حرکت، انگشتت را چپ و راست بکش",w/2f,h*.84f,paint)
    }

    private fun drawDialog(c:Canvas,title:String,primary:String,secondary:String) {
        drawPanel(c); paint.textAlign=Paint.Align.CENTER; paint.color=Color.WHITE; paint.textSize=w*.07f; c.drawText(title,w/2f,h*.35f,paint)
        paint.textSize=w*.043f; c.drawText("امتیاز: $score     رکورد: $best",w/2f,h*.44f,paint)
        mainButton.set(w*.16f,h*.54f,w*.84f,h*.64f); drawButton(c,mainButton,primary)
        secondButton.set(w*.16f,h*.68f,w*.84f,h*.78f); drawButton(c,secondButton,secondary)
    }
    private fun drawPanel(c:Canvas) { paint.color=Color.argb(225,5,20,34); c.drawRoundRect(w*.07f,h*.16f,w*.93f,h*.94f,34f,34f,paint) }
    private fun drawButton(c:Canvas,r:RectF,label:String) { paint.color=Color.rgb(56,203,157); c.drawRoundRect(r,22f,22f,paint); paint.color=Color.rgb(8,40,43); paint.textAlign=Paint.Align.CENTER; paint.textSize=w*.047f; c.drawText(label,r.centerX(),r.centerY()+w*.016f,paint) }

    private fun start() { items.clear(); score=0; lives=3; spawn=0f; hero=w/2f; target=hero; shieldUntil=0L; mode=Mode.PLAY; last=System.currentTimeMillis(); invalidate() }

    override fun onTouchEvent(e:MotionEvent):Boolean {
        when(e.action) {
            MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE -> { if(mode==Mode.PLAY && e.y>h*.17f) target=e.x.coerceIn(w*.06f,w*.94f); return true }
            MotionEvent.ACTION_UP -> {
                when(mode) {
                    Mode.MENU -> if(mainButton.contains(e.x,e.y)) start()
                    Mode.PLAY -> if(pauseButton.contains(e.x,e.y)) { mode=Mode.PAUSE; last=0L }
                    Mode.PAUSE -> if(mainButton.contains(e.x,e.y)) { mode=Mode.PLAY; last=System.currentTimeMillis() } else if(secondButton.contains(e.x,e.y)) mode=Mode.MENU
                    Mode.OVER -> if(mainButton.contains(e.x,e.y)) start() else if(secondButton.contains(e.x,e.y)) mode=Mode.MENU
                }
                invalidate(); return true
            }
        }
        return true
    }
}
