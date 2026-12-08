package com.zone.shadow

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(GameView(this))
    }

    @Suppress("DEPRECATION")
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }
}

class Mob(var x: Float, var y: Float, val kind: Int) {
    var hp = 0f
    var speed = 0f
    var dmg = 0f
    var r = 0f
    var atk = 0f
}

class Bullet(var x: Float, var y: Float, val vx: Float, val vy: Float) {
    var life = 0.7f
}

class Loot(val x: Float, val y: Float, val type: Int)

class Anom(val x: Float, val y: Float, val r: Float, val ph: Float)

class Deco(val x: Float, val y: Float, val s: Float, val k: Int)

class GameView(ctx: Context) : View(ctx) {
    private val U = resources.displayMetrics.density
    private val rnd = Random(System.nanoTime())
    private val prefs = ctx.getSharedPreferences("zone", Context.MODE_PRIVATE)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val world = 2200f * U

    private val mobs = ArrayList<Mob>()
    private val bullets = ArrayList<Bullet>()
    private val loot = ArrayList<Loot>()
    private val anoms = ArrayList<Anom>()
    private val decos = ArrayList<Deco>()

    private var state = 0 // 0 menu, 1 game, 2 dead
    private var last = 0L
    private var t = 0f
    private var deadT = 0f

    private var px = world / 2
    private var py = world / 2
    private var aimX = 1f
    private var aimY = 0f
    private var hp = 100f
    private var rad = 0f
    private var mag = 30
    private var reserve = 90
    private var meds = 2
    private var vodka = 1
    private var shotCd = 0f
    private var reload = 0f
    private var hurt = 0f
    private var wave = 0
    private var kills = 0
    private var waveTimer = 2f
    private var record = prefs.getInt("record", 0)
    private var camX = 0f
    private var camY = 0f

    private var stickId = -1
    private var stickAx = 0f
    private var stickAy = 0f
    private var knobX = 0f
    private var knobY = 0f
    private var moveX = 0f
    private var moveY = 0f
    private var fireId = -1

    init {
        for (i in 0 until 320) {
            decos.add(
                Deco(
                    rnd.nextFloat() * world,
                    rnd.nextFloat() * world,
                    (6f + rnd.nextFloat() * 16f) * U,
                    rnd.nextInt(3)
                )
            )
        }
    }

    // ---------- кнопки ----------
    private fun bx(i: Int): Float = when (i) {
        0 -> width - 100 * U
        1 -> width - 215 * U
        2 -> width - 60 * U
        else -> width - 190 * U
    }

    private fun by(i: Int): Float = when (i) {
        0 -> height - 100 * U
        1 -> height - 70 * U
        2 -> height - 215 * U
        else -> height - 185 * U
    }

    private fun br(i: Int): Float = if (i == 0) 64 * U else 38 * U

    private fun hitBtn(x: Float, y: Float): Int {
        for (i in 0..3) {
            val dx = x - bx(i)
            val dy = y - by(i)
            val r = br(i) * 1.2f
            if (dx * dx + dy * dy <= r * r) return i
        }
        return -1
    }

    // ---------- ввод ----------
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                touchDown(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    touchMove(e.getPointerId(i), e.getX(i), e.getY(i))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                touchUp(e.getPointerId(e.actionIndex))
            }
            MotionEvent.ACTION_CANCEL -> {
                stickId = -1
                fireId = -1
                moveX = 0f
                moveY = 0f
            }
        }
        return true
    }

    private fun touchDown(id: Int, x: Float, y: Float) {
        if (state == 0) {
            startGame()
            return
        }
        if (state == 2) {
            if (deadT > 1f) startGame()
            return
        }
        val b = hitBtn(x, y)
        if (b == 0) {
            fireId = id
        } else if (b == 1) {
            startReload()
        } else if (b == 2) {
            useMed()
        } else if (b == 3) {
            useVodka()
        } else if (x < width * 0.55f && stickId == -1) {
            stickId = id
            stickAx = x
            stickAy = y
            knobX = x
            knobY = y
        }
    }

    private fun touchMove(id: Int, x: Float, y: Float) {
        if (id == stickId) {
            var dx = x - stickAx
            var dy = y - stickAy
            val m = 55 * U
            val d = hypot(dx, dy)
            if (d > m) {
                dx = dx / d * m
                dy = dy / d * m
            }
            knobX = stickAx + dx
            knobY = stickAy + dy
            moveX = dx / m
            moveY = dy / m
        }
    }

    private fun touchUp(id: Int) {
        if (id == stickId) {
            stickId = -1
            moveX = 0f
            moveY = 0f
        }
        if (id == fireId) fireId = -1
    }

    // ---------- игровая логика ----------
    private fun pickType(): Int {
        val r = rnd.nextInt(10)
        return if (r < 5) 0 else if (r < 8) 1 else 2
    }

    private fun startGame() {
        state = 1
        px = world / 2
        py = world / 2
        hp = 100f
        rad = 0f
        mag = 30
        reserve = 90
        meds = 2
        vodka = 1
        shotCd = 0f
        reload = 0f
        hurt = 0f
        wave = 0
        kills = 0
        waveTimer = 2f
        stickId = -1
        fireId = -1
        moveX = 0f
        moveY = 0f
        mobs.clear()
        bullets.clear()
        loot.clear()
        anoms.clear()
        for (i in 0 until 16) {
            var ax = 0f
            var ay = 0f
            do {
                ax = 150 * U + rnd.nextFloat() * (world - 300 * U)
                ay = 150 * U + rnd.nextFloat() * (world - 300 * U)
            } while (hypot(ax - px, ay - py) < 260 * U)
            anoms.add(Anom(ax, ay, 34 * U + rnd.nextFloat() * 14 * U, rnd.nextFloat() * 6.28f))
        }
        for (i in 0 until 12) {
            loot.add(Loot(rnd.nextFloat() * world, rnd.nextFloat() * world, pickType()))
        }
    }

    private fun startReload() {
        if (reload <= 0f && mag < 30 && reserve > 0) reload = 1.4f
    }

    private fun useMed() {
        if (meds > 0 && hp < 100f) {
            meds--
            hp = min(100f, hp + 45f)
        }
    }

    private fun useVodka() {
        if (vodka > 0 && rad > 0f) {
            vodka--
            rad = max(0f, rad - 40f)
        }
    }

    private fun spawnWave() {
        wave++
        val n = min(4 + wave * 2, 28)
        for (i in 0 until n) {
            val a = rnd.nextFloat() * 6.2832f
            val d = (380f + rnd.nextFloat() * 120f) * U
            val x = (px + cos(a) * d).coerceIn(30 * U, world - 30 * U)
            val y = (py + sin(a) * d).coerceIn(30 * U, world - 30 * U)
            val flesh = wave >= 2 && rnd.nextInt(4) == 0
            val m = Mob(x, y, if (flesh) 1 else 0)
            if (flesh) {
                m.hp = 110f + wave * 6f
                m.speed = 70 * U
                m.dmg = 22f
                m.r = 20 * U
            } else {
                m.hp = 36f + wave * 2f
                m.speed = (105 + min(wave * 4, 40)) * U
                m.dmg = 10f
                m.r = 13 * U
            }
            mobs.add(m)
        }
        for (i in 0 until 2) {
            val lx = (px + (rnd.nextFloat() - 0.5f) * 400 * U).coerceIn(30 * U, world - 30 * U)
            val ly = (py + (rnd.nextFloat() - 0.5f) * 400 * U).coerceIn(30 * U, world - 30 * U)
            loot.add(Loot(lx, ly, pickType()))
        }
    }

    private fun update(dt: Float) {
        hurt = max(0f, hurt - dt)

        // движение
        val sp = 150 * U
        px = (px + moveX * sp * dt).coerceIn(10 * U, world - 10 * U)
        py = (py + moveY * sp * dt).coerceIn(10 * U, world - 10 * U)

        // прицел: ближайший мутант, иначе направление движения
        var near: Mob? = null
        var bd = 480f * U
        for (m in mobs) {
            val d = hypot(m.x - px, m.y - py)
            if (d < bd) {
                bd = d
                near = m
            }
        }
        if (near != null) {
            val d = max(1f, hypot(near.x - px, near.y - py))
            aimX = (near.x - px) / d
            aimY = (near.y - py) / d
        } else if (moveX != 0f || moveY != 0f) {
            val d = max(0.01f, hypot(moveX, moveY))
            aimX = moveX / d
            aimY = moveY / d
        }

        // стрельба и перезарядка
        shotCd -= dt
        if (reload > 0f) {
            reload -= dt
            if (reload <= 0f) {
                val take = min(30 - mag, reserve)
                mag += take
                reserve -= take
            }
        }
        if (mag == 0 && reload <= 0f) startReload()
        if (fireId != -1 && reload <= 0f && shotCd <= 0f && mag > 0) {
            mag--
            shotCd = 0.11f
            val a = atan2(aimY, aimX) + (rnd.nextFloat() - 0.5f) * 0.12f
            bullets.add(
                Bullet(
                    px + cos(a) * 18 * U,
                    py + sin(a) * 18 * U,
                    cos(a) * 900 * U,
                    sin(a) * 900 * U
                )
            )
        }

        // пули
        val bi = bullets.iterator()
        while (bi.hasNext()) {
            val b = bi.next()
            b.x += b.vx * dt
            b.y += b.vy * dt
            b.life -= dt
            var gone = b.life <= 0f
            if (!gone) {
                for (m in mobs) {
                    if (m.hp > 0f && hypot(m.x - b.x, m.y - b.y) < m.r + 4 * U) {
                        m.hp -= 20f
                        gone = true
                        break
                    }
                }
            }
            if (gone) bi.remove()
        }

        // мутанты
        val mi = mobs.iterator()
        while (mi.hasNext()) {
            val m = mi.next()
            if (m.hp <= 0f) {
                kills++
                if (rnd.nextInt(100) < 35) loot.add(Loot(m.x, m.y, pickType()))
                mi.remove()
                continue
            }
            val dx = px - m.x
            val dy = py - m.y
            val d = max(1f, hypot(dx, dy))
            if (d > 24 * U) {
                m.x += dx / d * m.speed * dt
                m.y += dy / d * m.speed * dt
            }
            m.atk -= dt
            if (d < m.r + 14 * U && m.atk <= 0f) {
                hp -= m.dmg
                hurt = 0.35f
                m.atk = 0.8f
            }
        }

        // аномалии и радиация
        var inZone = false
        for (a in anoms) {
            val d = hypot(px - a.x, py - a.y)
            if (d < a.r) {
                hp -= 30f * dt
                hurt = max(hurt, 0.2f)
            }
            if (d < a.r * 2.6f) {
                rad += 14f * dt * (1.3f - d / (a.r * 2.6f))
                inZone = true
            }
        }
        if (!inZone) rad = max(0f, rad - 0.8f * dt)
        rad = min(rad, 100f)
        if (rad > 40f) hp -= (rad - 40f) / 60f * 4f * dt

        // предметы
        val li = loot.iterator()
        while (li.hasNext()) {
            val l = li.next()
            if (hypot(px - l.x, py - l.y) < 26 * U) {
                if (l.type == 0) {
                    reserve += 30
                } else if (l.type == 1) {
                    meds++
                } else {
                    vodka++
                }
                li.remove()
            }
        }

        // волны
        if (mobs.isEmpty()) {
            waveTimer -= dt
            if (waveTimer <= 0f) {
                spawnWave()
                waveTimer = 3f
            }
        }

        // смерть
        if (hp <= 0f) {
            hp = 0f
            state = 2
            deadT = 0f
            fireId = -1
            stickId = -1
            moveX = 0f
            moveY = 0f
            if (wave > record) {
                record = wave
                prefs.edit().putInt("record", record).apply()
            }
        }
    }

    // ---------- отрисовка ----------
    private fun circle(c: Canvas, x: Float, y: Float, r: Float, col: Int) {
        paint.style = Paint.Style.FILL
        paint.color = col
        c.drawCircle(x, y, r, paint)
    }

    private fun ring(c: Canvas, x: Float, y: Float, r: Float, col: Int, w: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = w
        paint.color = col
        c.drawCircle(x, y, r, paint)
        paint.style = Paint.Style.FILL
    }

    private fun rect(c: Canvas, l: Float, tp: Float, r: Float, b: Float, col: Int) {
        paint.style = Paint.Style.FILL
        paint.color = col
        c.drawRect(l, tp, r, b, paint)
    }

    private fun text(
        c: Canvas, s: String, x: Float, y: Float, size: Float, col: Int,
        align: Paint.Align = Paint.Align.CENTER, bold: Boolean = false
    ) {
        paint.style = Paint.Style.FILL
        paint.color = col
        paint.textSize = size
        paint.textAlign = align
        paint.isFakeBoldText = bold
        c.drawText(s, x, y, paint)
        paint.isFakeBoldText = false
    }

    private fun bar(c: Canvas, x: Float, y: Float, w: Float, h: Float, frac: Float, col: Int, label: String) {
        rect(c, x, y, x + w, y + h, Color.argb(120, 0, 0, 0))
        rect(c, x, y, x + w * frac.coerceIn(0f, 1f), y + h, col)
        text(c, label, x + 4 * U, y + h - 3 * U, 11 * U, Color.WHITE, Paint.Align.LEFT, true)
    }

    private fun vis(x: Float, y: Float, m: Float): Boolean =
        x > camX - m && x < camX + width + m && y > camY - m && y < camY + height + m

    override fun onDraw(canvas: Canvas) {
        val now = System.nanoTime()
        var dt = if (last == 0L) 0.016f else (now - last) / 1e9f
        last = now
        if (dt > 0.05f) dt = 0.05f
        t += dt
        if (state == 1) update(dt) else deadT += dt
        drawAll(canvas)
        postInvalidateOnAnimation()
    }

    private fun drawAll(c: Canvas) {
        val cw = width.toFloat()
        val ch = height.toFloat()
        camX = (px - cw / 2).coerceIn(0f, max(0f, world - cw))
        camY = (py - ch / 2).coerceIn(0f, max(0f, world - ch))

        c.drawColor(Color.rgb(26, 33, 24))
        c.save()
        c.translate(-camX, -camY)

        // граница Зоны
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 6 * U
        paint.color = Color.rgb(90, 40, 40)
        c.drawRect(0f, 0f, world, world, paint)
        paint.style = Paint.Style.FILL

        // декор
        for (d in decos) {
            if (!vis(d.x, d.y, 40 * U)) continue
            when (d.k) {
                0 -> circle(c, d.x, d.y, d.s, Color.rgb(34, 46, 30))
                1 -> circle(c, d.x, d.y, d.s * 0.6f, Color.rgb(70, 72, 68))
                else -> {
                    circle(c, d.x, d.y, d.s * 0.9f, Color.rgb(20, 26, 18))
                    circle(c, d.x, d.y, d.s * 0.25f, Color.rgb(60, 44, 30))
                }
            }
        }

        // аномалии
        for (a in anoms) {
            if (!vis(a.x, a.y, a.r * 3)) continue
            val k = 0.6f + 0.4f * sin(t * 3f + a.ph)
            circle(c, a.x, a.y, a.r * 2.6f, Color.argb(26, 120, 255, 90))
            circle(c, a.x, a.y, a.r, Color.argb((70 + 90 * k).toInt(), 150, 90, 255))
            circle(c, a.x, a.y, a.r * (0.5f + 0.3f * k), Color.argb(200, 220, 200, 255))
            for (i in 0 until 5) {
                val aa = t * 2f + a.ph + i * 1.2566f
                circle(c, a.x + cos(aa) * a.r * 0.9f, a.y + sin(aa) * a.r * 0.9f, 3 * U, Color.WHITE)
            }
        }

        // предметы
        for (l in loot) {
            if (!vis(l.x, l.y, 30 * U)) continue
            circle(c, l.x, l.y, 16 * U, Color.argb(40, 255, 255, 200))
            val s = 8 * U
            when (l.type) {
                0 -> rect(c, l.x - s, l.y - s * 0.6f, l.x + s, l.y + s * 0.6f, Color.rgb(230, 190, 60))
                1 -> {
                    rect(c, l.x - s, l.y - s, l.x + s, l.y + s, Color.WHITE)
                    rect(c, l.x - s * 0.7f, l.y - s * 0.2f, l.x + s * 0.7f, l.y + s * 0.2f, Color.RED)
                    rect(c, l.x - s * 0.2f, l.y - s * 0.7f, l.x + s * 0.2f, l.y + s * 0.7f, Color.RED)
                }
                else -> {
                    rect(c, l.x - s * 0.5f, l.y - s, l.x + s * 0.5f, l.y + s, Color.rgb(90, 160, 220))
                    rect(c, l.x - s * 0.2f, l.y - s * 1.4f, l.x + s * 0.2f, l.y - s, Color.rgb(200, 200, 210))
                }
            }
        }

        // мутанты
        for (m in mobs) {
            if (!vis(m.x, m.y, 40 * U)) continue
            if (m.kind == 1) {
                circle(c, m.x, m.y, m.r, Color.rgb(150, 90, 100))
                ring(c, m.x, m.y, m.r, Color.rgb(80, 40, 50), 3 * U)
            } else {
                circle(c, m.x, m.y, m.r, Color.rgb(95, 55, 42))
            }
            val ex = px - m.x
            val ey = py - m.y
            val ed = max(1f, hypot(ex, ey))
            val fx = ex / ed
            val fy = ey / ed
            circle(c, m.x + fx * m.r * 0.5f - fy * m.r * 0.3f, m.y + fy * m.r * 0.5f + fx * m.r * 0.3f, 2.5f * U, Color.RED)
            circle(c, m.x + fx * m.r * 0.5f + fy * m.r * 0.3f, m.y + fy * m.r * 0.5f - fx * m.r * 0.3f, 2.5f * U, Color.RED)
        }

        // пули
        for (b in bullets) {
            circle(c, b.x, b.y, 3 * U, Color.rgb(255, 230, 120))
        }

        // игрок
        if (state != 2) {
            circle(c, px, py, 14 * U, Color.rgb(70, 90, 50))
            circle(c, px, py, 8 * U, Color.rgb(40, 55, 32))
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 5 * U
            paint.color = Color.rgb(30, 30, 30)
            c.drawLine(px, py, px + aimX * 26 * U, py + aimY * 26 * U, paint)
            paint.style = Paint.Style.FILL
        }
        c.restore()

        // радиационная и красная вспышки
        if (rad > 0f) {
            c.drawColor(Color.argb(min(90, (rad * 0.9f).toInt()), 80, 255, 60))
        }
        if (hurt > 0f) {
            c.drawColor(Color.argb((hurt / 0.35f * 90f).toInt().coerceIn(0, 90), 255, 0, 0))
        }

        if (state == 1) drawHud(c, cw, ch)
        if (state == 0) drawMenu(c, cw, ch)
        if (state == 2) drawDead(c, cw, ch)
    }

    private fun drawHud(c: Canvas, cw: Float, ch: Float) {
        bar(c, 16 * U, 14 * U, 170 * U, 16 * U, hp / 100f, Color.rgb(200, 40, 40), "HP ${hp.toInt()}")
        bar(c, 16 * U, 36 * U, 170 * U, 16 * U, rad / 100f, Color.rgb(160, 190, 40), "РАД ${rad.toInt()}")

        text(c, "Волна $wave", cw - 16 * U, 26 * U, 15 * U, Color.WHITE, Paint.Align.RIGHT, true)
        text(c, "Убито: $kills", cw - 16 * U, 46 * U, 13 * U, Color.LTGRAY, Paint.Align.RIGHT)
        text(c, "Мутантов: ${mobs.size}", cw - 16 * U, 64 * U, 13 * U, Color.LTGRAY, Paint.Align.RIGHT)

        if (mobs.isEmpty() && wave >= 0) {
            text(c, "Волна ${wave + 1} приближается...", cw / 2, 80 * U, 18 * U, Color.rgb(230, 200, 120), Paint.Align.CENTER, true)
        }
        if (reload > 0f) {
            text(c, "ПЕРЕЗАРЯДКА", cw / 2, ch - 30 * U, 16 * U, Color.rgb(230, 200, 120), Paint.Align.CENTER, true)
        }
        if (rad > 40f) {
            text(c, "Высокая радиация! Нужна водка", cw / 2, 110 * U, 14 * U, Color.rgb(190, 230, 80), Paint.Align.CENTER, true)
        }

        // джойстик
        if (stickId != -1) {
            ring(c, stickAx, stickAy, 55 * U, Color.argb(120, 255, 255, 255), 3 * U)
            circle(c, knobX, knobY, 22 * U, Color.argb(130, 255, 255, 255))
        } else {
            text(c, "Двигайтесь пальцем в этой части экрана", 20 * U, ch - 24 * U, 12 * U, Color.argb(110, 255, 255, 255), Paint.Align.LEFT)
        }

        // кнопки
        val fireOn = fireId != -1
        circle(c, bx(0), by(0), br(0), Color.argb(if (fireOn) 170 else 100, 220, 60, 40))
        ring(c, bx(0), by(0), br(0), Color.argb(200, 255, 255, 255), 3 * U)
        text(c, "$mag", bx(0), by(0) + 4 * U, 28 * U, Color.WHITE, Paint.Align.CENTER, true)
        text(c, "/ $reserve", bx(0), by(0) + 24 * U, 13 * U, Color.LTGRAY)

        circle(c, bx(1), by(1), br(1), Color.argb(100, 90, 90, 100))
        ring(c, bx(1), by(1), br(1), Color.argb(200, 255, 255, 255), 2 * U)
        text(c, "ПЕРЕЗ", bx(1), by(1) + 5 * U, 12 * U, Color.WHITE, Paint.Align.CENTER, true)

        circle(c, bx(2), by(2), br(2), Color.argb(100, 200, 40, 40))
        ring(c, bx(2), by(2), br(2), Color.argb(200, 255, 255, 255), 2 * U)
        text(c, "АПТЕКА", bx(2), by(2) - 2 * U, 11 * U, Color.WHITE, Paint.Align.CENTER, true)
        text(c, "x$meds", bx(2), by(2) + 14 * U, 14 * U, Color.WHITE, Paint.Align.CENTER, true)

        circle(c, bx(3), by(3), br(3), Color.argb(100, 60, 120, 200))
        ring(c, bx(3), by(3), br(3), Color.argb(200, 255, 255, 255), 2 * U)
        text(c, "ВОДКА", bx(3), by(3) - 2 * U, 11 * U, Color.WHITE, Paint.Align.CENTER, true)
        text(c, "x$vodka", bx(3), by(3) + 14 * U, 14 * U, Color.WHITE, Paint.Align.CENTER, true)
    }

    private fun drawMenu(c: Canvas, cw: Float, ch: Float) {
        c.drawColor(Color.argb(170, 0, 0, 0))
        text(c, "ТЕНЬ ЗОНЫ", cw / 2, ch * 0.30f, 44 * U, Color.rgb(200, 220, 90), Paint.Align.CENTER, true)
        text(c, "Пародия на выживание в Зоне", cw / 2, ch * 0.30f + 28 * U, 15 * U, Color.LTGRAY)
        text(c, "Слева: палец двигает сталкера. Справа: удерживайте красную кнопку, чтобы стрелять.", cw / 2, ch * 0.55f, 13 * U, Color.WHITE)
        text(c, "Цель наводится сама. Аномалии жгут, радиацию лечит водка, раны лечит аптечка.", cw / 2, ch * 0.55f + 20 * U, 13 * U, Color.WHITE)
        text(c, "Рекорд: волна $record", cw / 2, ch * 0.55f + 52 * U, 15 * U, Color.rgb(230, 200, 120), Paint.Align.CENTER, true)
        text(c, "Коснитесь экрана, чтобы начать", cw / 2, ch * 0.88f, 18 * U, Color.WHITE, Paint.Align.CENTER, true)
    }

    private fun drawDead(c: Canvas, cw: Float, ch: Float) {
        c.drawColor(Color.argb(150, 40, 0, 0))
        text(c, "ВЫ ПОГИБЛИ", cw / 2, ch * 0.34f, 42 * U, Color.rgb(230, 60, 50), Paint.Align.CENTER, true)
        text(c, "Волна: $wave   Убито: $kills", cw / 2, ch * 0.34f + 36 * U, 18 * U, Color.WHITE)
        text(c, "Рекорд: волна $record", cw / 2, ch * 0.34f + 62 * U, 16 * U, Color.rgb(230, 200, 120))
        if (deadT > 1f) {
            text(c, "Коснитесь экрана, чтобы начать заново", cw / 2, ch * 0.85f, 18 * U, Color.WHITE, Paint.Align.CENTER, true)
        }
    }
}