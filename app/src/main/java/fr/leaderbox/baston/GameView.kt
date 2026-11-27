package fr.leaderbox.baston

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

class GameView(context: Context) : SurfaceView(context), SurfaceHolder.Callback, Runnable {

    private var gameThread: Thread? = null
    @Volatile
    private var isRunning = false

    private val soundEngine = SoundEngine()
    private val headBitmaps = mutableMapOf<FighterId, Bitmap>()
    private var arenaBitmap: Bitmap? = null
    private lateinit var renderer: FighterRenderer

    private var screen = GameScreen.MENU
    private var mode = GameMode.STORY
    private var selectedHeroId = FighterId.STEPH
    private var selectedOpponentId = FighterId.SIMONS
    private var storyStage = 0 // 0 = Simons, 1 = GuiGui

    private var player = FighterState(FighterRoster.byId(FighterId.STEPH), 320f, true)
    private var enemy = FighterState(FighterRoster.byId(FighterId.SIMONS), 920f, false)

    // Combat timers & juice
    private var hitstopTimer = 0f
    private var shakeTimer = 0f
    private var shakeIntensity = 0f
    private var blackoutTimer = 0f
    private var introBannerTimer = 0f
    private var introBannerText = ""
    private var matchResultTitle = ""
    private var matchResultSubtitle = ""
    private var playerWonMatch = false
    private var globalTime = 0f

    // AI brain timers
    private var aiThinkTimer = 0f
    private var aiMoveDir = 0f
    private var aiJokeIndex = 0

    // Visual effects
    private val particles = mutableListOf<Particle>()
    private val floatingTexts = mutableListOf<FloatingText>()
    private val projectiles = mutableListOf<Projectile>()
    private var activeBubble: SpeechBubble? = null

    // Multi-touch ergonomic controls
    private var moveLeftHeld = false
    private var moveRightHeld = false
    private var guardHeld = false
    private var lastLeftTapTime = 0L
    private var lastRightTapTime = 0L

    // UI hitboxes computed dynamically per frame
    private val rectBtnLeft = RectF()
    private val rectBtnRight = RectF()
    private val rectBtnAttack = RectF()
    private val rectBtnGuard = RectF()
    private val rectBtnSpecial = RectF()
    private val rectBtnCounter = RectF()
    private val rectBtnMute = RectF()
    private val rectBtnHome = RectF()

    private val rectMenuStory = RectF()
    private val rectMenuVersus = RectF()
    private val rectSelectStart = RectF()
    private val rectSelectBack = RectF()
    private val heroCardRects = mutableListOf<Pair<FighterSpec, RectF>>()
    private val oppCardRects = mutableListOf<Pair<FighterSpec, RectF>>()
    private val rectEndPrimary = RectF()
    private val rectEndMenu = RectF()

    // Reusable paints
    private val paintFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val paintStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val paintText = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFakeBoldText = true }
    private val paintBmp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    init {
        holder.addCallback(this)
        isFocusable = true
        loadAssets()
    }

    private fun loadAssets() {
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        for (spec in FighterRoster.all) {
            BitmapFactory.decodeResource(resources, spec.headDrawableId, opts)?.let {
                headBitmaps[spec.id] = it
            }
        }
        arenaBitmap = BitmapFactory.decodeResource(resources, R.drawable.arena_leaderbox, opts)
        renderer = FighterRenderer(headBitmaps)
    }

    fun resume() {
        if (isRunning) return
        isRunning = true
        gameThread = Thread(this, "LeaderBoxGameLoop").apply { start() }
    }

    fun pause() {
        isRunning = false
        try {
            gameThread?.join(500)
        } catch (_: InterruptedException) {
        }
        gameThread = null
    }

    fun release() {
        pause()
        headBitmaps.values.forEach { it.recycle() }
        headBitmaps.clear()
        arenaBitmap?.recycle()
        arenaBitmap = null
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        resume()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        pause()
    }

    override fun run() {
        var lastNs = System.nanoTime()
        val targetFrameNs = 1_000_000_000L / 60L

        while (isRunning) {
            val nowNs = System.nanoTime()
            val rawDt = (nowNs - lastNs) / 1_000_000_000f
            lastNs = nowNs
            val dt = rawDt.coerceIn(0.001f, 0.033f)

            update(dt)

            var canvas: Canvas? = null
            try {
                canvas = holder.lockCanvas()
                if (canvas != null) {
                    synchronized(holder) {
                        render(canvas)
                    }
                }
            } finally {
                if (canvas != null) {
                    try {
                        holder.unlockCanvasAndPost(canvas)
                    } catch (_: Exception) {
                    }
                }
            }

            val frameTimeNs = System.nanoTime() - nowNs
            val sleepMs = (targetFrameNs - frameTimeNs) / 1_000_000L
            if (sleepMs > 1L) {
                try {
                    Thread.sleep(sleepMs)
                } catch (_: InterruptedException) {
                }
            }
        }
    }

    private fun startStoryMode() {
        mode = GameMode.STORY
        storyStage = 0
        selectedOpponentId = FighterId.SIMONS
        startFight()
    }

    private fun startFight() {
        val w = max(width.toFloat(), 1280f)
        player = FighterState(FighterRoster.byId(selectedHeroId), w * 0.25f, true)
        enemy = FighterState(FighterRoster.byId(selectedOpponentId), w * 0.75f, false)

        particles.clear()
        floatingTexts.clear()
        projectiles.clear()
        activeBubble = null
        hitstopTimer = 0f
        shakeTimer = 0f
        blackoutTimer = 0f
        aiThinkTimer = 0.4f
        aiMoveDir = 0f

        introBannerTimer = 1.6f
        introBannerText = if (mode == GameMode.STORY) {
            if (storyStage == 0) "COMBAT 1/2 : ${player.spec.name} VS SIMONS"
            else "BOSS FINAL : ${player.spec.name} VS GUIGUI"
        } else {
            "${player.spec.name} VS ${enemy.spec.name}"
        }

        screen = GameScreen.FIGHT
        sayCatchphrase(enemy, enemy.spec.catchphrases.first())
    }

    private fun update(dt: Float) {
        globalTime += dt
        if (screen != GameScreen.FIGHT) return

        if (introBannerTimer > 0f) {
            introBannerTimer = max(0f, introBannerTimer - dt)
        }
        if (shakeTimer > 0f) {
            shakeTimer = max(0f, shakeTimer - dt)
        }
        if (blackoutTimer > 0f) {
            blackoutTimer = max(0f, blackoutTimer - dt)
        }
        if (hitstopTimer > 0f) {
            hitstopTimer = max(0f, hitstopTimer - dt)
            return
        }

        val w = max(width.toFloat(), 1280f)
        val h = max(height.toFloat(), 720f)
        val groundY = h * 0.80f

        updateFighterTimers(player, dt)
        updateFighterTimers(enemy, dt)

        // Player movement & guard
        player.isGuarding = guardHeld && player.stunTimer <= 0f && player.sleepTimer <= 0f && player.attackTimer <= 0f
        val playerSpeedMult = when {
            player.stunTimer > 0f -> 0f
            player.sleepTimer > 0f -> 0.35f
            player.isGuarding -> 0.45f
            else -> 1f
        }
        val moveInput = (if (moveRightHeld) 1f else 0f) - (if (moveLeftHeld) 1f else 0f)
        player.vx = moveInput * player.spec.moveSpeed * playerSpeedMult
        player.x = (player.x + player.vx * dt).coerceIn(w * 0.09f, w * 0.91f)
        if (player.attackTimer <= 0f) {
            player.facingRight = enemy.x >= player.x
        }

        // AI logic
        updateEnemyAi(dt, w, groundY)

        // Process telegraphs finishing into signature specials!
        processTelegraphCompletion(player, enemy, groundY)
        processTelegraphCompletion(enemy, player, groundY)

        // Process active melee hits
        processMeleeHit(player, enemy, groundY)
        processMeleeHit(enemy, player, groundY)

        // Update projectiles (Simons's flying peanuts!)
        updateProjectiles(dt, w, groundY)

        // Update particles, floating texts, speech bubble
        updateEffects(dt)

        // Smooth HP bars
        player.displayHp += (player.hp - player.displayHp) * min(1f, dt * 10f)
        enemy.displayHp += (enemy.hp - enemy.displayHp) * min(1f, dt * 10f)

        // Check KO
        if (enemy.hp <= 0f || player.hp <= 0f) {
            soundEngine.play(SoundEngine.Sfx.KO)
            playerWonMatch = enemy.hp <= 0f
            if (playerWonMatch) {
                if (mode == GameMode.STORY && storyStage == 0) {
                    matchResultTitle = "SIMONS EST K.O. !"
                    matchResultSubtitle = "Il a posé ses bouteilles. Place au Boss Final : GuiGui !"
                } else {
                    matchResultTitle = "VICTOIRE DE ${player.spec.name} !"
                    matchResultSubtitle = "Le couloir LeaderBox est enfin sécurisé !"
                }
            } else {
                matchResultTitle = "K.O. ! ${enemy.spec.name} GAGNE"
                matchResultSubtitle = "Utilise le bouton doré CONTRE ! au bon moment !"
            }
            screen = GameScreen.MATCH_END
        }
    }

    private fun updateFighterTimers(f: FighterState, dt: Float) {
        f.animTime += dt
        if (f.attackTimer > 0f) f.attackTimer = max(0f, f.attackTimer - dt)
        if (f.attackCooldown > 0f) f.attackCooldown = max(0f, f.attackCooldown - dt)
        if (f.hurtTimer > 0f) f.hurtTimer = max(0f, f.hurtTimer - dt)
        if (f.stunTimer > 0f) f.stunTimer = max(0f, f.stunTimer - dt)
        if (f.sleepTimer > 0f) f.sleepTimer = max(0f, f.sleepTimer - dt)
        if (f.hyperArmorTimer > 0f) f.hyperArmorTimer = max(0f, f.hyperArmorTimer - dt)
        if (f.maskTimer > 0f) f.maskTimer = max(0f, f.maskTimer - dt)
        if (f.specialActiveTimer > 0f) f.specialActiveTimer = max(0f, f.specialActiveTimer - dt)
        if (f.flashWhiteTimer > 0f) f.flashWhiteTimer = max(0f, f.flashWhiteTimer - dt)

        // Passive special charge
        f.specialCharge = min(100f, f.specialCharge + dt * 5.5f)

        // Simons's Apéro gauge naturally cools down slowly unless he drinks
        if (f.spec.id == FighterId.SIMONS && f.aperoGauge > 0f) {
            f.aperoGauge = max(0f, f.aperoGauge - dt * 3.5f)
        }
    }

    private fun updateEnemyAi(dt: Float, w: Float, groundY: Float) {
        if (enemy.stunTimer > 0f) {
            enemy.vx = 0f
            return
        }

        val dist = player.x - enemy.x
        val absDist = abs(dist)
        if (enemy.attackTimer <= 0f) {
            enemy.facingRight = dist >= 0f
        }

        val speedMult = if (enemy.sleepTimer > 0f) 0.35f else 1f

        aiThinkTimer -= dt
        if (aiThinkTimer <= 0f) {
            aiThinkTimer = Random.nextFloat() * 0.35f + 0.25f
            enemy.isGuarding = false

            if (enemy.telegraphType == TelegraphType.NONE) {
                // Use special with clear telegraph so player can trigger signature counter!
                if (enemy.specialCharge >= 100f && absDist < 460f) {
                    triggerTelegraph(enemy)
                    aiMoveDir = 0f
                } else if (absDist > 155f) {
                    aiMoveDir = if (dist > 0f) 1f else -1f
                } else {
                    aiMoveDir = if (Random.nextFloat() < 0.25f) (if (dist > 0f) -0.6f else 0.6f) else 0f
                    if (Random.nextFloat() < 0.20f) {
                        enemy.isGuarding = true
                    } else if (enemy.attackCooldown <= 0f) {
                        startBasicAttack(enemy, groundY)
                    }
                }
            }
        }

        enemy.vx = aiMoveDir * enemy.spec.moveSpeed * 0.85f * speedMult
        enemy.x = (enemy.x + enemy.vx * dt).coerceIn(w * 0.09f, w * 0.91f)
    }

    private fun startBasicAttack(attacker: FighterState, groundY: Float) {
        if (attacker.stunTimer > 0f || attacker.attackCooldown > 0f) return
        attacker.attackTimer = 0.34f
        attacker.attackCooldown = if (attacker.sleepTimer > 0f) 0.72f else 0.44f
        attacker.hitAppliedThisSwing = false
        attacker.comboStep = (attacker.comboStep + 1) % 3

        // Random chance to shout a signature catchphrase
        if (Random.nextFloat() < 0.32f && activeBubble == null) {
            val line = attacker.spec.catchphrases.random()
            sayCatchphrase(attacker, line)
        }

        // Simons throws a peanut on every 3rd combo!
        if (attacker.spec.id == FighterId.SIMONS && attacker.comboStep == 2) {
            val dir = if (attacker.facingRight) 1f else -1f
            projectiles.add(
                Projectile(
                    x = attacker.x + dir * 55f,
                    y = groundY - 115f,
                    vx = dir * 640f,
                    vy = -40f,
                    owner = attacker,
                    damage = 55f,
                    label = "CAHOUÈTE !",
                    color = Color.rgb(210, 160, 90)
                )
            )
            soundEngine.play(SoundEngine.Sfx.BOTTLE)
        }
    }

    private fun triggerTelegraph(fighter: FighterState) {
        if (fighter.telegraphType != TelegraphType.NONE) return
        fighter.specialCharge = 0f
        fighter.telegraphMax = 1.45f
        fighter.telegraphTimer = fighter.telegraphMax

        when (fighter.spec.id) {
            FighterId.GUIGUI -> {
                fighter.telegraphType = TelegraphType.GUIGUI_PROUT
                sayCatchphrase(fighter, "Oups... mon ventre gargouille !")
            }
            FighterId.SIMONS -> {
                fighter.telegraphType = TelegraphType.SIMONS_APERO
                sayCatchphrase(fighter, "J'ai soif ! Tournée générale !")
            }
            FighterId.GREG -> {
                fighter.telegraphType = TelegraphType.GREG_FURIE
                sayCatchphrase(fighter, "Je vais tout faire péter !")
            }
            FighterId.CHRISTOPHE -> {
                fighter.telegraphType = TelegraphType.CHRISTOPHE_BLAGUE
                sayCatchphrase(fighter, "J'ai une blague, tu veux que je te la raconte ?")
            }
            FighterId.STEPH -> {
                fighter.telegraphType = TelegraphType.STEPH_BLACKOUT
                sayCatchphrase(fighter, "C'est pas dans mon planning.")
            }
        }
    }

    private fun processTelegraphCompletion(user: FighterState, target: FighterState, groundY: Float) {
        if (user.telegraphType == TelegraphType.NONE) return
        user.telegraphTimer -= 1f / 60f
        if (user.telegraphTimer > 0f) return

        val type = user.telegraphType
        user.telegraphType = TelegraphType.NONE
        val dir = if (user.facingRight) 1f else -1f

        when (type) {
            TelegraphType.GUIGUI_PROUT -> {
                soundEngine.play(SoundEngine.Sfx.FART)
                triggerShake(0.45f, 18f)
                sayCatchphrase(user, "MÉGA PROUT !! C'est la pizza, pas moi !")
                // Spawn huge toxic green/yellow gas cloud
                for (i in 0 until 38) {
                    particles.add(
                        Particle(
                            x = user.x + dir * Random.nextFloat() * 140f,
                            y = groundY - 45f - Random.nextFloat() * 90f,
                            vx = dir * (160f + Random.nextFloat() * 280f),
                            vy = -25f + Random.nextFloat() * 50f,
                            radius = 28f + Random.nextFloat() * 34f,
                            color = if (i % 2 == 0) Color.rgb(139, 195, 74) else Color.rgb(205, 220, 57),
                            alpha = 210,
                            life = 1.6f,
                            maxLife = 1.6f,
                            isGas = true
                        )
                    )
                }
                if (abs(target.x - user.x) < 360f) {
                    if (target.maskTimer > 0f) {
                        addFloatingText(target.x, groundY - 220f, "PROTÉGÉ PAR LE MASQUE !", Color.CYAN, 1.15f)
                    } else {
                        applyDamage(target, 210f, dir * 240f, groundY, heavy = true)
                        target.stunTimer = 1.1f
                    }
                }
            }

            TelegraphType.SIMONS_APERO -> {
                soundEngine.play(SoundEngine.Sfx.BOTTLE)
                user.aperoGauge = min(100f, user.aperoGauge + 45f)
                sayCatchphrase(user, "Quelqu'un a une cacahuète ?!")
                // Volley of 3 peanuts
                for (k in -1..1) {
                    projectiles.add(
                        Projectile(
                            x = user.x + dir * 60f,
                            y = groundY - 120f + k * 24f,
                            vx = dir * (620f + k * 55f),
                            vy = k * 45f,
                            owner = user,
                            damage = 75f,
                            label = "CAHOUÈTE !",
                            color = Color.rgb(255, 193, 7)
                        )
                    )
                }
                if (user.aperoGauge >= 95f) {
                    user.stunTimer = 1.6f
                    user.aperoGauge = 0f
                    addFloatingText(user.x, groundY - 220f, "TROP D'APÉRO ! IL TANGUE !", Color.YELLOW, 1.1f)
                }
            }

            TelegraphType.GREG_FURIE -> {
                soundEngine.play(SoundEngine.Sfx.HEAVY)
                user.hyperArmorTimer = 4.0f
                user.x += dir * 130f
                sayCatchphrase(user, "JE VAIS TOUT FAIRE PÉTER !!")
                addFloatingText(user.x, groundY - 220f, "HYPER-ARMOR INARRÊTABLE !", Color.rgb(255, 87, 34), 1.15f)
                if (abs(target.x - user.x) < 230f) {
                    applyDamage(target, 185f, dir * 180f, groundY, heavy = true)
                }
            }

            TelegraphType.CHRISTOPHE_BLAGUE -> {
                soundEngine.play(SoundEngine.Sfx.SLEEP)
                val jokes = user.spec.catchphrases.drop(1)
                val joke = jokes[aiJokeIndex % jokes.size]
                aiJokeIndex++
                activeBubble = SpeechBubble(user, joke, 3.4f, 3.4f, isJoke = true)
                target.sleepTimer = 3.5f
                applyDamage(target, 140f, dir * 70f, groundY, heavy = false)
                addFloatingText(target.x, groundY - 220f, "ENDORMİ PAR L'ENNUI ! Zzz...", Color.rgb(129, 212, 250), 1.15f)
            }

            TelegraphType.STEPH_BLACKOUT -> {
                soundEngine.play(SoundEngine.Sfx.BLACKOUT)
                blackoutTimer = 1.75f
                triggerShake(0.4f, 16f)
                user.x = (target.x - dir * 110f).coerceIn(120f, max(width.toFloat(), 1280f) - 120f)
                applyDamage(target, 225f, dir * 210f, groundY, heavy = true)
                addFloatingText(target.x, groundY - 230f, "COUPURE ÉLECTRIQUE ! -225", Color.rgb(255, 214, 0), 1.25f)
            }

            TelegraphType.NONE -> {}
        }
    }

    private fun processMeleeHit(attacker: FighterState, defender: FighterState, groundY: Float) {
        if (attacker.attackTimer <= 0f || attacker.hitAppliedThisSwing) return
        if (attacker.attackTimer > 0.22f) return // Wait for strike apex

        val reach = 175f
        val dist = abs(defender.x - attacker.x)
        val facingTarget = (attacker.facingRight && defender.x >= attacker.x) ||
            (!attacker.facingRight && defender.x <= attacker.x)

        if (dist <= reach && facingTarget) {
            attacker.hitAppliedThisSwing = true
            val dir = if (attacker.facingRight) 1f else -1f
            val dmg = attacker.spec.attackPower * (1f + attacker.comboStep * 0.14f)
            applyDamage(defender, dmg, dir * 65f, groundY, heavy = attacker.comboStep == 2)
            attacker.specialCharge = min(100f, attacker.specialCharge + 16f)
            if (attacker.spec.id == FighterId.SIMONS) {
                attacker.aperoGauge = min(100f, attacker.aperoGauge + 14f)
            }
        }
    }

    private fun applyDamage(
        defender: FighterState,
        rawDamage: Float,
        knockback: Float,
        groundY: Float,
        heavy: Boolean
    ) {
        val blocked = defender.isGuarding
        val finalDmg = if (blocked) rawDamage * 0.22f else rawDamage
        defender.hp = max(0f, defender.hp - finalDmg)
        defender.flashWhiteTimer = 0.10f
        defender.specialCharge = min(100f, defender.specialCharge + 10f)

        // Greg's Hyper-Armor keeps him attacking without flinching!
        if (!blocked && defender.hyperArmorTimer <= 0f) {
            defender.hurtTimer = if (heavy) 0.30f else 0.18f
            defender.x = (defender.x + knockback).coerceIn(100f, max(width.toFloat(), 1280f) - 100f)
        } else if (defender.hyperArmorTimer > 0f) {
            addFloatingText(defender.x, groundY - 235f, "IL CONTINUE !", Color.rgb(255, 87, 34), 0.95f)
        }

        soundEngine.play(if (heavy) SoundEngine.Sfx.HEAVY else SoundEngine.Sfx.PUNCH)
        if (heavy) {
            hitstopTimer = 0.045f
            triggerShake(0.22f, 12f)
        }

        val label = if (blocked) "BLOQUÉ (-${finalDmg.toInt()})" else "-${finalDmg.toInt()} !"
        val col = if (blocked) Color.rgb(100, 181, 246) else if (heavy) Color.rgb(255, 214, 0) else Color.WHITE
        addFloatingText(defender.x, groundY - 195f, label, col, if (heavy) 1.2f else 1.0f)

        // Hit sparks
        for (i in 0 until (if (heavy) 14 else 7)) {
            val ang = Random.nextFloat() * 2f * Math.PI.toFloat()
            val spd = 120f + Random.nextFloat() * 260f
            particles.add(
                Particle(
                    x = defender.x,
                    y = groundY - 125f,
                    vx = cos(ang) * spd,
                    vy = sin(ang) * spd,
                    radius = 5f + Random.nextFloat() * 5f,
                    color = if (blocked) Color.CYAN else Color.rgb(255, 214, 0),
                    alpha = 255,
                    life = 0.28f,
                    maxLife = 0.28f
                )
            )
        }
    }

    private fun updateProjectiles(dt: Float, w: Float, groundY: Float) {
        val it = projectiles.iterator()
        while (it.hasNext()) {
            val p = it.next()
            p.x += p.vx * dt
            p.y += p.vy * dt
            val target = if (p.owner === player) enemy else player
            if (abs(p.x - target.x) < 65f && abs(p.y - (groundY - 120f)) < 85f) {
                val dir = if (p.vx >= 0f) 1f else -1f
                applyDamage(target, p.damage, dir * 55f, groundY, heavy = false)
                it.remove()
            } else if (p.x < 0f || p.x > w) {
                it.remove()
            }
        }
    }

    private fun updateEffects(dt: Float) {
        val pit = particles.iterator()
        while (pit.hasNext()) {
            val p = pit.next()
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.life -= dt
            if (p.life <= 0f) pit.remove()
        }

        val tit = floatingTexts.iterator()
        while (tit.hasNext()) {
            val t = tit.next()
            t.y += t.vy * dt
            t.life -= dt
            if (t.life <= 0f) tit.remove()
        }

        activeBubble?.let { b ->
            b.timeLeft -= dt
            if (b.timeLeft <= 0f) activeBubble = null
        }
    }

    private fun triggerSignatureCounter() {
        if (enemy.telegraphType == TelegraphType.NONE) return
        soundEngine.play(SoundEngine.Sfx.COUNTER)
        val groundY = max(height.toFloat(), 720f) * 0.80f
        val counterLine = enemy.spec.counterSpeechLine
        sayCatchphrase(player, counterLine)

        when (enemy.telegraphType) {
            TelegraphType.GUIGUI_PROUT -> {
                player.maskTimer = 3.2f
                addFloatingText(player.x, groundY - 230f, "MASQUE ÉQUIPÉ ! IMMUNITÉ !", Color.CYAN, 1.15f)
            }
            TelegraphType.SIMONS_APERO -> {
                enemy.telegraphType = TelegraphType.NONE
                enemy.stunTimer = 1.8f
                applyDamage(enemy, 130f, 90f, groundY, heavy = true)
                addFloatingText(enemy.x, groundY - 230f, "CONTRE APÉRO ! IL TRÉBUCHE !", Color.rgb(255, 214, 0), 1.15f)
            }
            TelegraphType.GREG_FURIE -> {
                enemy.telegraphType = TelegraphType.NONE
                enemy.stunTimer = 1.7f
                addFloatingText(enemy.x, groundY - 230f, "DISTRAIT PAR LA PALETTE !", Color.rgb(255, 214, 0), 1.15f)
            }
            TelegraphType.CHRISTOPHE_BLAGUE -> {
                enemy.telegraphType = TelegraphType.NONE
                enemy.stunTimer = 1.6f
                addFloatingText(enemy.x, groundY - 230f, "FLATTE ! BLAGUE ANNULÉE !", Color.rgb(129, 212, 250), 1.15f)
            }
            TelegraphType.STEPH_BLACKOUT -> {
                enemy.telegraphType = TelegraphType.NONE
                enemy.stunTimer = 1.7f
                addFloatingText(enemy.x, groundY - 230f, "ALERTE SLACK ! COUPURE ANNULÉE !", Color.rgb(255, 214, 0), 1.15f)
            }
            TelegraphType.NONE -> {}
        }
        player.specialCharge = min(100f, player.specialCharge + 25f)
    }

    private fun sayCatchphrase(speaker: FighterState, text: String) {
        activeBubble = SpeechBubble(speaker, text, 2.3f, 2.3f, isJoke = false)
    }

    private fun addFloatingText(x: Float, y: Float, text: String, color: Int, scale: Float) {
        floatingTexts.add(FloatingText(x, y, -55f, text, color, 1.15f, 1.15f, scale))
    }

    private fun triggerShake(duration: Float, intensity: Float) {
        shakeTimer = duration
        shakeIntensity = intensity
    }

    // ==================== RENDERING ====================

    private fun render(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.save()
        if (shakeTimer > 0f) {
            val sx = (Random.nextFloat() * 2f - 1f) * shakeIntensity
            val sy = (Random.nextFloat() * 2f - 1f) * shakeIntensity
            canvas.translate(sx, sy)
        }

        drawArenaBackground(canvas, w, h)

        when (screen) {
            GameScreen.MENU -> drawMenuScreen(canvas, w, h)
            GameScreen.SELECT -> drawSelectScreen(canvas, w, h)
            GameScreen.FIGHT -> drawFightScreen(canvas, w, h)
            GameScreen.MATCH_END -> {
                drawFightScreen(canvas, w, h)
                drawMatchEndOverlay(canvas, w, h)
            }
        }

        canvas.restore()
    }

    private fun drawArenaBackground(canvas: Canvas, w: Float, h: Float) {
        val bg = arenaBitmap
        if (bg != null) {
            canvas.drawBitmap(bg, null, RectF(0f, 0f, w, h), paintBmp)
        } else {
            canvas.drawColor(Color.rgb(28, 36, 32))
        }

        // Subtle atmospheric vignette & floor contrast gradient so fighters pop cleanly
        paintFill.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.argb(95, 10, 14, 12),
                Color.argb(25, 0, 0, 0),
                Color.argb(145, 12, 16, 14)
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paintFill)
        paintFill.shader = null
    }

    private fun drawMenuScreen(canvas: Canvas, w: Float, h: Float) {
        // Dark backdrop card
        paintFill.color = Color.argb(150, 10, 15, 12)
        canvas.drawRect(0f, 0f, w, h, paintFill)

        // Comic Title Banner
        val titleY = h * 0.24f
        paintText.textAlign = Paint.Align.CENTER
        paintText.textSize = h * 0.115f
        paintText.color = Color.rgb(18, 18, 22)
        canvas.drawText("LEADERBOX BASTON", w * 0.5f + 6f, titleY + 6f, paintText)
        paintText.color = Color.rgb(255, 214, 0)
        canvas.drawText("LEADERBOX BASTON", w * 0.5f, titleY, paintText)

        paintText.textSize = h * 0.042f
        paintText.color = Color.rgb(220, 245, 225)
        canvas.drawText("LES COULOIRS JAUNES & VERTS SONT SOUS TENSION !", w * 0.5f, titleY + h * 0.065f, paintText)

        // Character lineup preview strip
        val roster = FighterRoster.all
        val spacing = w * 0.155f
        val startX = w * 0.5f - spacing * 2f
        val headY = h * 0.49f
        val headR = h * 0.085f
        roster.forEachIndexed { idx, spec ->
            val cx = startX + idx * spacing
            val bob = sin(globalTime * 4f + idx) * 6f
            paintFill.color = if (spec.team == Team.HERO) Color.rgb(14, 118, 54) else Color.rgb(183, 28, 28)
            canvas.drawCircle(cx, headY + bob, headR + 6f, paintFill)
            paintStroke.color = Color.rgb(255, 214, 0)
            paintStroke.strokeWidth = 4f
            canvas.drawCircle(cx, headY + bob, headR + 6f, paintStroke)

            headBitmaps[spec.id]?.let { bmp ->
                canvas.drawBitmap(
                    bmp,
                    null,
                    RectF(cx - headR, headY - headR + bob, cx + headR, headY + headR + bob),
                    paintBmp
                )
            }
            paintText.textSize = h * 0.032f
            paintText.color = Color.WHITE
            canvas.drawText(spec.name, cx, headY + headR + h * 0.045f, paintText)
        }

        // Two big tactile buttons
        val btnW = w * 0.34f
        val btnH = h * 0.135f
        val btnY = h * 0.74f
        rectMenuStory.set(w * 0.5f - btnW - w * 0.025f, btnY, w * 0.5f - w * 0.025f, btnY + btnH)
        rectMenuVersus.set(w * 0.5f + w * 0.025f, btnY, w * 0.5f + btnW + w * 0.025f, btnY + btnH)

        drawComicButton(canvas, rectMenuStory, "MODE HISTOIRE", "Affronte Simons puis GuiGui", Color.rgb(255, 214, 0), Color.rgb(18, 18, 22))
        drawComicButton(canvas, rectMenuVersus, "DUEL LIBRE 1v1", "Choisis ton héros & ton rival", Color.rgb(14, 118, 54), Color.WHITE)
    }

    private fun drawSelectScreen(canvas: Canvas, w: Float, h: Float) {
        paintFill.color = Color.argb(185, 10, 14, 12)
        canvas.drawRect(0f, 0f, w, h, paintFill)

        paintText.textAlign = Paint.Align.CENTER
        paintText.textSize = h * 0.065f
        paintText.color = Color.rgb(255, 214, 0)
        val header = if (mode == GameMode.STORY) "CHOISIS TON COMBATTANT (GENTILS)" else "CHOISIS TON COMBATTANT & TON ADVERSAIRE"
        canvas.drawText(header, w * 0.5f, h * 0.10f, paintText)

        heroCardRects.clear()
        oppCardRects.clear()

        val selectableHeroes = if (mode == GameMode.STORY) FighterRoster.heroes() else FighterRoster.all
        val cardW = (w * 0.86f) / selectableHeroes.size - 16f
        val cardH = h * 0.36f
        val topY = h * 0.15f
        val startX = w * 0.07f

        selectableHeroes.forEachIndexed { idx, spec ->
            val left = startX + idx * (cardW + 16f)
            val rect = RectF(left, topY, left + cardW, topY + cardH)
            heroCardRects.add(spec to rect)
            val isSelected = spec.id == selectedHeroId

            paintFill.color = if (isSelected) Color.rgb(24, 138, 66) else Color.argb(210, 28, 34, 32)
            canvas.drawRoundRect(rect, 18f, 18f, paintFill)
            paintStroke.color = if (isSelected) Color.rgb(255, 214, 0) else Color.rgb(110, 120, 115)
            paintStroke.strokeWidth = if (isSelected) 6f else 3f
            canvas.drawRoundRect(rect, 18f, 18f, paintStroke)

            val headR = min(cardW * 0.28f, cardH * 0.28f)
            val cx = rect.centerX()
            val cy = rect.top + headR + 14f
            headBitmaps[spec.id]?.let { bmp ->
                canvas.drawBitmap(bmp, null, RectF(cx - headR, cy - headR, cx + headR, cy + headR), paintBmp)
            }
            paintText.textSize = h * 0.036f
            paintText.color = Color.WHITE
            canvas.drawText(spec.name, cx, cy + headR + h * 0.042f, paintText)

            paintText.textSize = h * 0.024f
            paintText.color = Color.rgb(255, 214, 0)
            canvas.drawText(spec.specialName, cx, cy + headR + h * 0.078f, paintText)
        }

        // Second row: Opponent selector in VERSUS mode, or Story Boss preview in STORY mode
        val row2Y = h * 0.55f
        if (mode == GameMode.VERSUS) {
            paintText.textSize = h * 0.038f
            paintText.color = Color.rgb(255, 138, 128)
            canvas.drawText("ADVERSAIRE :", w * 0.5f, row2Y - 10f, paintText)

            val allList = FighterRoster.all
            val oW = (w * 0.86f) / allList.size - 16f
            val oH = h * 0.21f
            allList.forEachIndexed { idx, spec ->
                val left = startX + idx * (oW + 16f)
                val rect = RectF(left, row2Y + 6f, left + oW, row2Y + 6f + oH)
                oppCardRects.add(spec to rect)
                val isOpp = spec.id == selectedOpponentId
                paintFill.color = if (isOpp) Color.rgb(183, 28, 28) else Color.argb(200, 28, 34, 32)
                canvas.drawRoundRect(rect, 16f, 16f, paintFill)
                paintStroke.color = if (isOpp) Color.rgb(255, 214, 0) else Color.GRAY
                paintStroke.strokeWidth = if (isOpp) 5f else 2.5f
                canvas.drawRoundRect(rect, 16f, 16f, paintStroke)

                val hr = oH * 0.30f
                val cx = rect.centerX()
                val cy = rect.top + hr + 8f
                headBitmaps[spec.id]?.let { bmp ->
                    canvas.drawBitmap(bmp, null, RectF(cx - hr, cy - hr, cx + hr, cy + hr), paintBmp)
                }
                paintText.textSize = h * 0.030f
                paintText.color = Color.WHITE
                canvas.drawText(spec.name, cx, rect.bottom - 12f, paintText)
            }
        } else {
            val heroSpec = FighterRoster.byId(selectedHeroId)
            paintText.textSize = h * 0.036f
            paintText.color = Color.WHITE
            canvas.drawText("${heroSpec.name} — ${heroSpec.styleLabel}", w * 0.5f, row2Y + h * 0.05f, paintText)
            paintText.textSize = h * 0.032f
            paintText.color = Color.rgb(255, 214, 0)
            canvas.drawText("Spécial : ${heroSpec.specialDesc}", w * 0.5f, row2Y + h * 0.11f, paintText)
        }

        // Bottom Start / Back buttons
        rectSelectBack.set(w * 0.07f, h * 0.83f, w * 0.27f, h * 0.94f)
        rectSelectStart.set(w * 0.62f, h * 0.83f, w * 0.93f, h * 0.94f)
        drawComicButton(canvas, rectSelectBack, "RETOUR", "", Color.rgb(66, 72, 76), Color.WHITE)
        drawComicButton(canvas, rectSelectStart, "COMBATTRE !", "", Color.rgb(255, 214, 0), Color.rgb(18, 18, 22))
    }

    private fun drawFightScreen(canvas: Canvas, w: Float, h: Float) {
        val groundY = h * 0.80f
        val unitScale = (h / 720f).coerceIn(0.75f, 1.45f)
        val isBlackout = blackoutTimer > 0f

        // Pitch blackout overlay for Steph's ultimate!
        if (isBlackout) {
            paintFill.color = Color.argb(242, 4, 4, 8)
            canvas.drawRect(0f, 0f, w, h, paintFill)
        }

        // Draw fighters (player & enemy)
        renderer.drawFighter(canvas, player, groundY, unitScale, isBlackout)
        renderer.drawFighter(canvas, enemy, groundY, unitScale, isBlackout)

        // Draw projectiles (flying peanuts!)
        for (p in projectiles) {
            paintFill.color = p.color
            canvas.drawOval(RectF(p.x - 16f, p.y - 10f, p.x + 16f, p.y + 10f), paintFill)
            paintStroke.color = Color.BLACK
            paintStroke.strokeWidth = 3f
            canvas.drawOval(RectF(p.x - 16f, p.y - 10f, p.x + 16f, p.y + 10f), paintStroke)
            paintText.textSize = 22f * unitScale
            paintText.color = Color.rgb(255, 214, 0)
            canvas.drawText(p.label, p.x, p.y - 18f, paintText)
        }

        // Draw particles (toxic green/yellow gas clouds + hit sparks)
        for (p in particles) {
            val ratio = (p.life / p.maxLife).coerceIn(0f, 1f)
            paintFill.color = Color.argb((p.alpha * ratio).toInt(), Color.red(p.color), Color.green(p.color), Color.blue(p.color))
            canvas.drawCircle(p.x, p.y, p.radius * (if (p.isGas) (1.4f - ratio * 0.4f) else 1f), paintFill)
        }

        // Draw floating damage / comic texts
        for (t in floatingTexts) {
            val ratio = (t.life / t.maxLife).coerceIn(0f, 1f)
            paintText.textAlign = Paint.Align.CENTER
            paintText.textSize = 30f * unitScale * t.scale
            paintText.color = Color.argb((255 * ratio).toInt(), 0, 0, 0)
            canvas.drawText(t.text, t.x + 3f, t.y + 3f, paintText)
            paintText.color = Color.argb((255 * ratio).toInt(), Color.red(t.color), Color.green(t.color), Color.blue(t.color))
            canvas.drawText(t.text, t.x, t.y, paintText)
        }

        // Non-intrusive Comic Speech Bubble in upper ceiling zone
        activeBubble?.let { drawComicSpeechBubble(canvas, it, w, h, unitScale) }

        // Arcade HUD (HP bars, portraits, Special meters, Simons Apéro gauge)
        drawArcadeHud(canvas, w, h, unitScale)

        // Intro round banner
        if (introBannerTimer > 0f) {
            val alpha = (min(1f, introBannerTimer * 2f) * 230).toInt()
            paintFill.color = Color.argb(alpha, 14, 118, 54)
            canvas.drawRect(0f, h * 0.36f, w, h * 0.50f, paintFill)
            paintText.textAlign = Paint.Align.CENTER
            paintText.textSize = h * 0.055f
            paintText.color = Color.rgb(255, 214, 0)
            canvas.drawText(introBannerText, w * 0.5f, h * 0.448f, paintText)
        }

        // Ergonomic multi-touch controls
        drawTouchControls(canvas, w, h, unitScale)
    }

    private fun drawComicSpeechBubble(
        canvas: Canvas,
        bubble: SpeechBubble,
        w: Float,
        h: Float,
        unitScale: Float
    ) {
        val text = bubble.text
        paintText.textSize = (if (bubble.isJoke) 23f else 25f) * unitScale
        paintText.textAlign = Paint.Align.CENTER

        // Wrap text cleanly into max 2 lines so it stays compact and non-intrusive
        val lines = wrapText(text, 38)
        val maxLineW = lines.maxOf { paintText.measureText(it) }
        val boxW = maxLineW + 44f * unitScale
        val lineH = 29f * unitScale
        val boxH = lines.size * lineH + 22f * unitScale

        val cx = bubble.speaker.x.coerceIn(boxW * 0.55f + 20f, w - boxW * 0.55f - 20f)
        val topY = h * 0.175f
        val rect = RectF(cx - boxW * 0.5f, topY, cx + boxW * 0.5f, topY + boxH)

        // White/cream BD bubble with crisp black border and pointer tail
        paintFill.color = if (bubble.isJoke) Color.rgb(232, 245, 253) else Color.rgb(255, 253, 240)
        canvas.drawRoundRect(rect, 20f * unitScale, 20f * unitScale, paintFill)

        val tail = Path().apply {
            moveTo(cx - 12f * unitScale, rect.bottom - 2f)
            lineTo(cx + 12f * unitScale, rect.bottom - 2f)
            lineTo(bubble.speaker.x.coerceIn(rect.left + 16f, rect.right - 16f), rect.bottom + 18f * unitScale)
            close()
        }
        canvas.drawPath(tail, paintFill)

        paintStroke.color = Color.rgb(18, 18, 22)
        paintStroke.strokeWidth = 3.5f
        canvas.drawRoundRect(rect, 20f * unitScale, 20f * unitScale, paintStroke)
        canvas.drawPath(tail, paintStroke)

        paintText.color = Color.rgb(18, 18, 22)
        lines.forEachIndexed { i, line ->
            canvas.drawText(line, cx, rect.top + 26f * unitScale + i * lineH, paintText)
        }
    }

    private fun drawArcadeHud(canvas: Canvas, w: Float, h: Float, unitScale: Float) {
        val barTop = h * 0.032f
        val barH = h * 0.042f
        val barW = w * 0.34f
        val avatarR = h * 0.048f

        // Player HUD (Left)
        val pAvatarX = w * 0.055f
        val pAvatarY = barTop + barH * 0.7f
        drawAvatarBadge(canvas, player, pAvatarX, pAvatarY, avatarR)

        val pBarLeft = pAvatarX + avatarR + 12f
        drawHpAndSpecialBars(canvas, player, pBarLeft, barTop, barW, barH, leftToRight = true, unitScale = unitScale)

        // Enemy HUD (Right)
        val eAvatarX = w * 0.945f
        val eAvatarY = barTop + barH * 0.7f
        drawAvatarBadge(canvas, enemy, eAvatarX, eAvatarY, avatarR)

        val eBarRight = eAvatarX - avatarR - 12f
        drawHpAndSpecialBars(canvas, enemy, eBarRight - barW, barTop, barW, barH, leftToRight = false, unitScale = unitScale)

        // Top Center VS + Mute & Home buttons
        paintText.textAlign = Paint.Align.CENTER
        paintText.textSize = h * 0.045f
        paintText.color = Color.rgb(255, 214, 0)
        canvas.drawText("VS", w * 0.5f, barTop + barH * 0.85f, paintText)

        val iconBtnSize = h * 0.055f
        rectBtnHome.set(w * 0.5f - iconBtnSize - 8f, barTop + barH + 6f, w * 0.5f - 8f, barTop + barH + 6f + iconBtnSize)
        rectBtnMute.set(w * 0.5f + 8f, barTop + barH + 6f, w * 0.5f + iconBtnSize + 8f, barTop + barH + 6f + iconBtnSize)

        drawSmallIconPill(canvas, rectBtnHome, "⌂", unitScale)
        drawSmallIconPill(canvas, rectBtnMute, if (soundEngine.muted) "🔇" else "🔊", unitScale)
    }

    private fun drawAvatarBadge(canvas: Canvas, f: FighterState, cx: Float, cy: Float, r: Float) {
        paintFill.color = if (f.spec.team == Team.HERO) Color.rgb(14, 118, 54) else Color.rgb(183, 28, 28)
        canvas.drawCircle(cx, cy, r + 4f, paintFill)
        paintStroke.color = Color.rgb(255, 214, 0)
        paintStroke.strokeWidth = 3.5f
        canvas.drawCircle(cx, cy, r + 4f, paintStroke)
        headBitmaps[f.spec.id]?.let { bmp ->
            canvas.drawBitmap(bmp, null, RectF(cx - r, cy - r, cx + r, cy + r), paintBmp)
        }
    }

    private fun drawHpAndSpecialBars(
        canvas: Canvas,
        f: FighterState,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        leftToRight: Boolean,
        unitScale: Float
    ) {
        // Background
        paintFill.color = Color.argb(210, 20, 24, 28)
        canvas.drawRoundRect(RectF(left, top, left + width, top + height), 10f, 10f, paintFill)

        // Trailing damage bar
        val dispRatio = (f.displayHp / f.spec.maxHp).coerceIn(0f, 1f)
        val hpRatio = (f.hp / f.spec.maxHp).coerceIn(0f, 1f)

        paintFill.color = Color.rgb(229, 57, 53)
        val dispRect = if (leftToRight) RectF(left, top, left + width * dispRatio, top + height)
        else RectF(left + width * (1f - dispRatio), top, left + width, top + height)
        canvas.drawRoundRect(dispRect, 10f, 10f, paintFill)

        // Active HP bar
        paintFill.color = if (f.spec.team == Team.HERO) Color.rgb(67, 160, 71) else Color.rgb(255, 160, 0)
        val hpRect = if (leftToRight) RectF(left, top, left + width * hpRatio, top + height)
        else RectF(left + width * (1f - hpRatio), top, left + width, top + height)
        canvas.drawRoundRect(hpRect, 10f, 10f, paintFill)

        paintStroke.color = Color.WHITE
        paintStroke.strokeWidth = 2.5f
        canvas.drawRoundRect(RectF(left, top, left + width, top + height), 10f, 10f, paintStroke)

        // Fighter name
        paintText.textSize = 22f * unitScale
        paintText.color = Color.WHITE
        paintText.textAlign = if (leftToRight) Paint.Align.LEFT else Paint.Align.RIGHT
        canvas.drawText(f.spec.name, if (leftToRight) left + 8f else left + width - 8f, top + height * 0.74f, paintText)

        // Special charge bar below HP
        val spTop = top + height + 6f
        val spH = height * 0.42f
        val spRatio = (f.specialCharge / 100f).coerceIn(0f, 1f)
        paintFill.color = Color.argb(190, 18, 22, 26)
        canvas.drawRoundRect(RectF(left, spTop, left + width, spTop + spH), 6f, 6f, paintFill)
        paintFill.color = if (spRatio >= 1f) Color.rgb(0, 229, 255) else Color.rgb(41, 182, 246)
        val spRect = if (leftToRight) RectF(left, spTop, left + width * spRatio, spTop + spH)
        else RectF(left + width * (1f - spRatio), spTop, left + width, spTop + spH)
        canvas.drawRoundRect(spRect, 6f, 6f, paintFill)

        // Simons Apéro gauge if Simons is in the fight!
        if (f.spec.id == FighterId.SIMONS) {
            val apTop = spTop + spH + 5f
            val apRatio = (f.aperoGauge / 100f).coerceIn(0f, 1f)
            paintFill.color = Color.argb(180, 30, 15, 20)
            canvas.drawRoundRect(RectF(left, apTop, left + width * 0.65f, apTop + spH * 0.85f), 5f, 5f, paintFill)
            paintFill.color = Color.rgb(198, 40, 40)
            canvas.drawRoundRect(RectF(left, apTop, left + width * 0.65f * apRatio, apTop + spH * 0.85f), 5f, 5f, paintFill)
            paintText.textSize = 16f * unitScale
            paintText.color = Color.rgb(255, 205, 210)
            paintText.textAlign = Paint.Align.LEFT
            canvas.drawText("JAUGE APÉRO", left + 4f, apTop + spH * 0.72f, paintText)
        }
    }

    private fun drawSmallIconPill(canvas: Canvas, rect: RectF, label: String, unitScale: Float) {
        paintFill.color = Color.argb(190, 25, 30, 34)
        canvas.drawRoundRect(rect, 10f, 10f, paintFill)
        paintStroke.color = Color.WHITE
        paintStroke.strokeWidth = 2f
        canvas.drawRoundRect(rect, 10f, 10f, paintStroke)
        paintText.textAlign = Paint.Align.CENTER
        paintText.textSize = 22f * unitScale
        paintText.color = Color.WHITE
        canvas.drawText(label, rect.centerX(), rect.centerY() + 8f * unitScale, paintText)
    }

    private fun drawTouchControls(canvas: Canvas, w: Float, h: Float, unitScale: Float) {
        val padBottom = h * 0.965f
        val moveBtnSize = h * 0.145f
        val leftX = w * 0.035f

        rectBtnLeft.set(leftX, padBottom - moveBtnSize, leftX + moveBtnSize, padBottom)
        rectBtnRight.set(leftX + moveBtnSize + 18f, padBottom - moveBtnSize, leftX + moveBtnSize * 2f + 18f, padBottom)

        drawActionCircle(canvas, rectBtnLeft, "◀", moveLeftHeld, Color.rgb(38, 50, 56), unitScale)
        drawActionCircle(canvas, rectBtnRight, "▶", moveRightHeld, Color.rgb(38, 50, 56), unitScale)

        // Right side action buttons: GARDE, COUP, SPÉCIAL
        val actSize = h * 0.145f
        val rightEdge = w * 0.965f
        rectBtnAttack.set(rightEdge - actSize, padBottom - actSize, rightEdge, padBottom)
        rectBtnSpecial.set(rightEdge - actSize * 2f - 18f, padBottom - actSize, rightEdge - actSize - 18f, padBottom)
        rectBtnGuard.set(rightEdge - actSize * 3f - 36f, padBottom - actSize, rightEdge - actSize * 2f - 36f, padBottom)

        val spReady = player.specialCharge >= 100f
        drawActionCircle(canvas, rectBtnGuard, "GARDE", guardHeld, Color.rgb(25, 118, 210), unitScale)
        drawActionCircle(
            canvas,
            rectBtnSpecial,
            if (spReady) "SPÉCIAL!" else "${player.specialCharge.toInt()}%",
            spReady,
            if (spReady) Color.rgb(0, 188, 212) else Color.rgb(45, 55, 62),
            unitScale
        )
        drawActionCircle(canvas, rectBtnAttack, "COUP", player.attackTimer > 0.18f, Color.rgb(211, 47, 47), unitScale)

        // Dynamic Glowing Contextual Counter Button when opponent telegraphs!
        if (enemy.telegraphType != TelegraphType.NONE) {
            val pulse = 0.5f + 0.5f * sin(globalTime * 18f)
            val cw = w * 0.36f
            val ch = h * 0.115f
            rectBtnCounter.set(w * 0.5f - cw * 0.5f, padBottom - ch - 6f, w * 0.5f + cw * 0.5f, padBottom - 6f)

            paintFill.color = Color.rgb(255, (190 + 24 * pulse).toInt(), 0)
            canvas.drawRoundRect(rectBtnCounter, 22f, 22f, paintFill)
            paintStroke.color = Color.rgb(18, 18, 22)
            paintStroke.strokeWidth = 5f
            canvas.drawRoundRect(rectBtnCounter, 22f, 22f, paintStroke)

            paintText.textAlign = Paint.Align.CENTER
            paintText.textSize = 20f * unitScale
            paintText.color = Color.rgb(183, 28, 28)
            canvas.drawText("⚡ CONTRE SIGNATURE !", rectBtnCounter.centerX(), rectBtnCounter.top + 26f * unitScale, paintText)

            paintText.textSize = 24f * unitScale
            paintText.color = Color.rgb(18, 18, 22)
            canvas.drawText(enemy.spec.counterButtonLabel, rectBtnCounter.centerX(), rectBtnCounter.bottom - 16f * unitScale, paintText)
        } else {
            rectBtnCounter.setEmpty()
        }
    }

    private fun drawActionCircle(
        canvas: Canvas,
        rect: RectF,
        label: String,
        active: Boolean,
        baseColor: Int,
        unitScale: Float
    ) {
        paintFill.color = if (active) Color.rgb(255, 214, 0) else Color.argb(215, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
        canvas.drawOval(rect, paintFill)
        paintStroke.color = Color.WHITE
        paintStroke.strokeWidth = if (active) 5f else 3f
        canvas.drawOval(rect, paintStroke)

        paintText.textAlign = Paint.Align.CENTER
        paintText.textSize = 22f * unitScale
        paintText.color = if (active) Color.rgb(18, 18, 22) else Color.WHITE
        canvas.drawText(label, rect.centerX(), rect.centerY() + 8f * unitScale, paintText)
    }

    private fun drawMatchEndOverlay(canvas: Canvas, w: Float, h: Float) {
        paintFill.color = Color.argb(200, 10, 14, 12)
        canvas.drawRect(0f, 0f, w, h, paintFill)

        paintText.textAlign = Paint.Align.CENTER
        paintText.textSize = h * 0.085f
        paintText.color = if (playerWonMatch) Color.rgb(255, 214, 0) else Color.rgb(255, 82, 82)
        canvas.drawText(matchResultTitle, w * 0.5f, h * 0.36f, paintText)

        paintText.textSize = h * 0.042f
        paintText.color = Color.WHITE
        canvas.drawText(matchResultSubtitle, w * 0.5f, h * 0.45f, paintText)

        val btnW = w * 0.30f
        val btnH = h * 0.125f
        val btnY = h * 0.58f
        rectEndPrimary.set(w * 0.5f - btnW - 20f, btnY, w * 0.5f - 20f, btnY + btnH)
        rectEndMenu.set(w * 0.5f + 20f, btnY, w * 0.5f + btnW + 20f, btnY + btnH)

        val primaryLabel = when {
            playerWonMatch && mode == GameMode.STORY && storyStage == 0 -> "AFFRONTER GUIGUI !"
            playerWonMatch -> "REJOUER"
            else -> "REVANCHE !"
        }
        drawComicButton(canvas, rectEndPrimary, primaryLabel, "", Color.rgb(255, 214, 0), Color.rgb(18, 18, 22))
        drawComicButton(canvas, rectEndMenu, "MENU PRINCIPAL", "", Color.rgb(14, 118, 54), Color.WHITE)
    }

    private fun drawComicButton(
        canvas: Canvas,
        rect: RectF,
        title: String,
        subtitle: String,
        bgColor: Int,
        fgColor: Int
    ) {
        paintFill.color = bgColor
        canvas.drawRoundRect(rect, 20f, 20f, paintFill)
        paintStroke.color = Color.rgb(18, 18, 22)
        paintStroke.strokeWidth = 4.5f
        canvas.drawRoundRect(rect, 20f, 20f, paintStroke)

        paintText.textAlign = Paint.Align.CENTER
        paintText.color = fgColor
        if (subtitle.isEmpty()) {
            paintText.textSize = rect.height() * 0.36f
            canvas.drawText(title, rect.centerX(), rect.centerY() + rect.height() * 0.13f, paintText)
        } else {
            paintText.textSize = rect.height() * 0.32f
            canvas.drawText(title, rect.centerX(), rect.centerY() - rect.height() * 0.05f, paintText)
            paintText.textSize = rect.height() * 0.20f
            canvas.drawText(subtitle, rect.centerX(), rect.centerY() + rect.height() * 0.26f, paintText)
        }
    }

    private fun wrapText(text: String, maxChars: Int): List<String> {
        if (text.length <= maxChars) return listOf(text)
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            if (current.isNotEmpty() && current.length + word.length + 1 > maxChars) {
                lines.add(current.toString())
                current = StringBuilder(word)
            } else {
                if (current.isNotEmpty()) current.append(" ")
                current.append(word)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines.take(2)
    }

    // ==================== MULTI-TOUCH INPUT ====================

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val action = event.actionMasked
        val idx = event.actionIndex
        val x = event.getX(idx)
        val y = event.getY(idx)

        when (screen) {
            GameScreen.MENU -> {
                if (action == MotionEvent.ACTION_DOWN) {
                    if (rectMenuStory.contains(x, y)) {
                        soundEngine.play(SoundEngine.Sfx.COUNTER)
                        mode = GameMode.STORY
                        if (FighterRoster.heroes().none { it.id == selectedHeroId }) {
                            selectedHeroId = FighterId.STEPH
                        }
                        screen = GameScreen.SELECT
                    } else if (rectMenuVersus.contains(x, y)) {
                        soundEngine.play(SoundEngine.Sfx.COUNTER)
                        mode = GameMode.VERSUS
                        screen = GameScreen.SELECT
                    }
                }
            }

            GameScreen.SELECT -> {
                if (action == MotionEvent.ACTION_DOWN) {
                    for ((spec, rect) in heroCardRects) {
                        if (rect.contains(x, y)) {
                            selectedHeroId = spec.id
                            soundEngine.play(SoundEngine.Sfx.PUNCH)
                        }
                    }
                    for ((spec, rect) in oppCardRects) {
                        if (rect.contains(x, y)) {
                            selectedOpponentId = spec.id
                            soundEngine.play(SoundEngine.Sfx.PUNCH)
                        }
                    }
                    if (rectSelectBack.contains(x, y)) {
                        screen = GameScreen.MENU
                    } else if (rectSelectStart.contains(x, y)) {
                        soundEngine.play(SoundEngine.Sfx.COUNTER)
                        if (mode == GameMode.STORY) {
                            startStoryMode()
                        } else {
                            startFight()
                        }
                    }
                }
            }

            GameScreen.FIGHT -> {
                if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
                    if (rectBtnHome.contains(x, y)) {
                        moveLeftHeld = false
                        moveRightHeld = false
                        guardHeld = false
                        screen = GameScreen.MENU
                        return true
                    }
                    if (rectBtnMute.contains(x, y)) {
                        soundEngine.muted = !soundEngine.muted
                        return true
                    }
                    if (!rectBtnCounter.isEmpty && rectBtnCounter.contains(x, y)) {
                        triggerSignatureCounter()
                        return true
                    }
                    if (rectBtnAttack.contains(x, y)) {
                        startBasicAttack(player, max(height.toFloat(), 720f) * 0.80f)
                        return true
                    }
                    if (rectBtnSpecial.contains(x, y) && player.specialCharge >= 100f) {
                        triggerTelegraph(player)
                        return true
                    }
                    if (rectBtnLeft.contains(x, y)) {
                        val now = System.currentTimeMillis()
                        if (now - lastLeftTapTime < 260L) {
                            player.x = max(width * 0.09f, player.x - 115f)
                        }
                        lastLeftTapTime = now
                    }
                    if (rectBtnRight.contains(x, y)) {
                        val now = System.currentTimeMillis()
                        if (now - lastRightTapTime < 260L) {
                            player.x = min(width * 0.91f, player.x + 115f)
                        }
                        lastRightTapTime = now
                    }
                }
                recomputeHeldButtons(event)
            }

            GameScreen.MATCH_END -> {
                if (action == MotionEvent.ACTION_DOWN) {
                    if (rectEndPrimary.contains(x, y)) {
                        if (playerWonMatch && mode == GameMode.STORY && storyStage == 0) {
                            storyStage = 1
                            selectedOpponentId = FighterId.GUIGUI
                        }
                        startFight()
                    } else if (rectEndMenu.contains(x, y)) {
                        screen = GameScreen.MENU
                    }
                }
            }
        }
        return true
    }

    private fun recomputeHeldButtons(event: MotionEvent) {
        val action = event.actionMasked
        val upIdx = if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_CANCEL) {
            event.actionIndex
        } else -1

        var left = false
        var right = false
        var guard = false

        for (i in 0 until event.pointerCount) {
            if (i == upIdx) continue
            val px = event.getX(i)
            val py = event.getY(i)
            if (rectBtnLeft.contains(px, py)) left = true
            if (rectBtnRight.contains(px, py)) right = true
            if (rectBtnGuard.contains(px, py)) guard = true
        }
        moveLeftHeld = left
        moveRightHeld = right
        guardHeld = guard
    }
}
