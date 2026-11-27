package fr.leaderbox.baston

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class FighterRenderer(
    private val headBitmaps: Map<FighterId, Bitmap>
) {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.rgb(18, 18, 22)
        strokeWidth = 4.2f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(115, 0, 0, 0)
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    fun drawFighter(
        canvas: Canvas,
        f: FighterState,
        groundY: Float,
        unitScale: Float,
        isBlackout: Boolean
    ) {
        val sx = f.spec.scaleX * unitScale
        val sy = f.spec.scaleY * unitScale
        val dir = if (f.facingRight) 1f else -1f

        val moving = kotlin.math.abs(f.vx) > 25f
        val walkCycle = if (moving) sin(f.animTime * 13f) else 0f
        val idleBob = sin(f.animTime * 4.5f) * 4f * unitScale
        val attackProgress = if (f.attackTimer > 0f) (1f - f.attackTimer / 0.34f).coerceIn(0f, 1f) else 0f
        val punchExtend = sin(attackProgress * PI.toFloat()) * 58f * unitScale

        val hurtRecoil = if (f.hurtTimer > 0f && f.hyperArmorTimer <= 0f) -dir * 16f * unitScale else 0f
        val staggerWobble = if (f.stunTimer > 0f || f.sleepTimer > 0f) sin(f.animTime * 9f) * 8f else 0f

        val baseX = f.x + hurtRecoil
        val baseY = groundY

        // 1. Ground contact shadow
        val shadowW = 78f * sx
        val shadowH = 18f * unitScale
        canvas.drawOval(
            RectF(baseX - shadowW, baseY - shadowH * 0.5f, baseX + shadowW, baseY + shadowH * 0.5f),
            shadowPaint
        )

        // If pitch blackout during Steph's special, draw dramatic silhouette + glowing eyes/sparks
        if (isBlackout) {
            drawBlackoutSilhouette(canvas, f, baseX, baseY, sx, sy, dir, unitScale)
            return
        }

        // 2. Hyper-Armor aura for Greg or Telegraph glow
        if (f.hyperArmorTimer > 0f) {
            fillPaint.color = Color.argb(95, 255, 87, 34)
            canvas.drawOval(
                RectF(baseX - 88f * sx, baseY - 245f * sy, baseX + 88f * sx, baseY + 12f),
                fillPaint
            )
            strokePaint.color = Color.rgb(255, 193, 7)
            strokePaint.strokeWidth = 3.5f
            canvas.drawOval(
                RectF(baseX - 84f * sx, baseY - 240f * sy, baseX + 84f * sx, baseY + 8f),
                strokePaint
            )
            strokePaint.color = Color.rgb(18, 18, 22)
            strokePaint.strokeWidth = 4.2f
        }

        if (f.telegraphType != TelegraphType.NONE) {
            val pulse = 0.5f + 0.5f * sin(f.animTime * 22f)
            fillPaint.color = Color.argb((70 + 80 * pulse).toInt(), 255, 214, 0)
            canvas.drawCircle(baseX, baseY - 125f * sy, (95f + 16f * pulse) * sx, fillPaint)
        }

        // GuiGui stomach rumble waves before Mega Prout
        if (f.telegraphType == TelegraphType.GUIGUI_PROUT) {
            val wave = (f.animTime * 3.5f) % 1f
            strokePaint.color = Color.argb(((1f - wave) * 220).toInt(), 139, 195, 74)
            strokePaint.strokeWidth = 5f
            canvas.drawCircle(baseX, baseY - 82f * sy, (35f + wave * 95f) * sx, strokePaint)
            strokePaint.color = Color.rgb(18, 18, 22)
            strokePaint.strokeWidth = 4.2f
        }

        canvas.save()
        canvas.translate(baseX, baseY)
        canvas.rotate(staggerWobble + (if (f.hurtTimer > 0f && f.hyperArmorTimer <= 0f) -dir * 7f else 0f))

        // 3. Legs & South Park style shoes (with Karate crane kick for Christophe or Muay Thai knee for Steph!)
        val isChristopheKata = f.spec.id == FighterId.CHRISTOPHE && (f.attackTimer > 0f || f.specialActiveTimer > 0f)
        val isStephKick = f.spec.id == FighterId.STEPH && f.attackTimer > 0f

        val legYTop = -62f * sy + idleBob * 0.3f
        val leftFootX = -22f * sx + walkCycle * 18f * sx
        val rightFootX = 22f * sx - walkCycle * 18f * sx

        // Back leg
        drawLegAndShoe(canvas, -16f * sx, legYTop, leftFootX, -6f * unitScale, f.spec.pantsColor, unitScale, dir)

        // Front leg (animated kick/kata if attacking)
        if (isChristopheKata) {
            // Crane kata raised knee!
            drawLegAndShoe(
                canvas,
                16f * sx,
                legYTop,
                dir * 42f * sx,
                -42f * sy,
                f.spec.pantsColor,
                unitScale,
                dir
            )
        } else if (isStephKick) {
            // Muay Thai high knee / roundhouse kick!
            drawLegAndShoe(
                canvas,
                16f * sx,
                legYTop,
                dir * (38f * sx + punchExtend * 0.85f),
                -56f * sy,
                f.spec.pantsColor,
                unitScale,
                dir
            )
        } else {
            drawLegAndShoe(canvas, 16f * sx, legYTop, rightFootX, -6f * unitScale, f.spec.pantsColor, unitScale, dir)
        }

        // 4. Torso (South Park trapezoid / rounded belly silhouette)
        val torsoBottomY = -56f * sy + idleBob * 0.4f
        val torsoTopY = -146f * sy + idleBob * 0.7f
        val bottomHalfW = if (f.spec.id == FighterId.GUIGUI) 64f * sx else 44f * sx
        val topHalfW = if (f.spec.id == FighterId.GUIGUI) 48f * sx else 36f * sx

        val torsoPath = Path().apply {
            moveTo(-topHalfW, torsoTopY)
            lineTo(topHalfW, torsoTopY)
            quadTo(bottomHalfW + 10f * sx, (torsoTopY + torsoBottomY) * 0.5f, bottomHalfW, torsoBottomY)
            quadTo(0f, torsoBottomY + 12f * sy, -bottomHalfW, torsoBottomY)
            quadTo(-bottomHalfW - 10f * sx, (torsoTopY + torsoBottomY) * 0.5f, -topHalfW, torsoTopY)
            close()
        }
        fillPaint.color = if (f.flashWhiteTimer > 0f) Color.WHITE else f.spec.shirtColor
        canvas.drawPath(torsoPath, fillPaint)
        canvas.drawPath(torsoPath, strokePaint)

        // Character-specific outfit details
        drawOutfitDetails(canvas, f, torsoTopY, torsoBottomY, topHalfW, bottomHalfW, sx, sy, dir, unitScale)

        // 5. Back Arm & Prop (e.g. Simons's Red Wine Bottle!)
        val shoulderY = torsoTopY + 18f * sy
        val backHandX = -dir * (42f * sx) - walkCycle * 10f * sx
        val backHandY = shoulderY + 34f * sy
        drawArmAndMitten(canvas, -dir * (topHalfW - 4f), shoulderY, backHandX, backHandY, f.spec.shirtColor, unitScale)
        if (f.spec.id == FighterId.SIMONS) {
            drawWineBottle(canvas, backHandX, backHandY, dir, unitScale)
        }

        // 6. Front Arm & Prop (Pizza for GuiGui, Whisky for Simons, Karate chop / Muay Thai elbow / Fury punch)
        val guardLift = if (f.isGuarding) -24f * sy else 0f
        val frontHandX = dir * (44f * sx + punchExtend) + walkCycle * 10f * sx
        val frontHandY = shoulderY + 26f * sy + guardLift - (if (f.attackTimer > 0f) 18f * sy else 0f)
        drawArmAndMitten(canvas, dir * (topHalfW - 4f), shoulderY, frontHandX, frontHandY, f.spec.shirtColor, unitScale)

        when (f.spec.id) {
            FighterId.GUIGUI -> drawPizzaSlice(canvas, frontHandX, frontHandY, dir, unitScale)
            FighterId.SIMONS -> drawWhiskyBottle(canvas, frontHandX, frontHandY, dir, unitScale)
            else -> {}
        }

        // 7. Real Photo Head Cutout (oversized South Park proportions so faces are 100% recognizable!)
        val headSize = 118f * unitScale * (if (f.spec.id == FighterId.GUIGUI) 1.08f else 1.0f)
        val headCenterY = torsoTopY - headSize * 0.44f + idleBob
        val headTilt = when {
            f.hurtTimer > 0f && f.hyperArmorTimer <= 0f -> -dir * 14f
            f.attackTimer > 0f -> dir * 10f
            f.sleepTimer > 0f -> dir * 16f
            else -> sin(f.animTime * 4.5f) * 2.5f
        }

        canvas.save()
        canvas.translate(dir * 4f * unitScale, headCenterY)
        canvas.rotate(headTilt)

        val headBmp = headBitmaps[f.spec.id]
        if (headBmp != null) {
            val dst = RectF(-headSize * 0.5f, -headSize * 0.5f, headSize * 0.5f, headSize * 0.5f)
            canvas.drawBitmap(headBmp, null, dst, bitmapPaint)
        }

        // 8. Animated Comic Facial Overlays (preserve face visibility while adding hilarious expressions!)
        drawComicOverlays(canvas, f, headSize, dir, unitScale)

        canvas.restore()

        // 9. Guard Shield Bubble if guarding
        if (f.isGuarding) {
            fillPaint.color = Color.argb(75, 33, 150, 243)
            canvas.drawCircle(dir * 26f * sx, torsoTopY + 10f * sy, 76f * unitScale, fillPaint)
            strokePaint.color = Color.rgb(100, 181, 246)
            strokePaint.strokeWidth = 4f
            canvas.drawCircle(dir * 26f * sx, torsoTopY + 10f * sy, 76f * unitScale, strokePaint)
            strokePaint.color = Color.rgb(18, 18, 22)
            strokePaint.strokeWidth = 4.2f
        }

        canvas.restore()
    }

    private fun drawBlackoutSilhouette(
        canvas: Canvas,
        f: FighterState,
        baseX: Float,
        baseY: Float,
        sx: Float,
        sy: Float,
        dir: Float,
        unitScale: Float
    ) {
        // Pitch dark silhouette with glowing comic eyes!
        fillPaint.color = Color.rgb(10, 10, 14)
        canvas.drawOval(RectF(baseX - 42f * sx, baseY - 150f * sy, baseX + 42f * sx, baseY - 15f * sy), fillPaint)
        canvas.drawCircle(baseX, baseY - 190f * sy, 48f * unitScale, fillPaint)

        // Glowing eyes (bright yellow for Steph, white for opponent)
        fillPaint.color = if (f.spec.id == FighterId.STEPH) Color.rgb(255, 214, 0) else Color.WHITE
        val eyeY = baseY - 194f * sy
        canvas.drawOval(RectF(baseX + dir * 6f - 10f, eyeY - 6f, baseX + dir * 6f + 6f, eyeY + 6f), fillPaint)
        canvas.drawOval(RectF(baseX + dir * 24f - 8f, eyeY - 6f, baseX + dir * 24f + 8f, eyeY + 6f), fillPaint)
    }

    private fun drawLegAndShoe(
        canvas: Canvas,
        hipX: Float,
        hipY: Float,
        footX: Float,
        footY: Float,
        pantsColor: Int,
        unitScale: Float,
        dir: Float
    ) {
        strokePaint.strokeWidth = 18f * unitScale
        strokePaint.color = pantsColor
        canvas.drawLine(hipX, hipY, footX, footY - 8f * unitScale, strokePaint)

        strokePaint.strokeWidth = 4.2f
        strokePaint.color = Color.rgb(18, 18, 22)
        // South Park rounded shoe
        val shoeRect = RectF(
            footX - 16f * unitScale + dir * 4f * unitScale,
            footY - 14f * unitScale,
            footX + 20f * unitScale + dir * 4f * unitScale,
            footY + 4f * unitScale
        )
        fillPaint.color = Color.rgb(28, 30, 35)
        canvas.drawRoundRect(shoeRect, 10f * unitScale, 10f * unitScale, fillPaint)
        canvas.drawRoundRect(shoeRect, 10f * unitScale, 10f * unitScale, strokePaint)
    }

    private fun drawArmAndMitten(
        canvas: Canvas,
        shoulderX: Float,
        shoulderY: Float,
        handX: Float,
        handY: Float,
        sleeveColor: Int,
        unitScale: Float
    ) {
        // Sleeve outline + fill
        strokePaint.strokeWidth = 18f * unitScale
        strokePaint.color = Color.rgb(18, 18, 22)
        canvas.drawLine(shoulderX, shoulderY, handX, handY, strokePaint)

        strokePaint.strokeWidth = 12f * unitScale
        strokePaint.color = sleeveColor
        canvas.drawLine(shoulderX, shoulderY, handX, handY, strokePaint)

        // South Park mitten hand
        strokePaint.strokeWidth = 4f
        strokePaint.color = Color.rgb(18, 18, 22)
        fillPaint.color = Color.rgb(245, 206, 174)
        canvas.drawCircle(handX, handY, 13f * unitScale, fillPaint)
        canvas.drawCircle(handX, handY, 13f * unitScale, strokePaint)
    }

    private fun drawOutfitDetails(
        canvas: Canvas,
        f: FighterState,
        topY: Float,
        bottomY: Float,
        topW: Float,
        bottomW: Float,
        sx: Float,
        sy: Float,
        dir: Float,
        unitScale: Float
    ) {
        when (f.spec.id) {
            FighterId.CHRISTOPHE -> {
                // Black Karate Belt!
                val beltY = bottomY - 16f * sy
                fillPaint.color = Color.rgb(22, 22, 26)
                canvas.drawRect(-bottomW + 2f, beltY - 6f * sy, bottomW - 2f, beltY + 6f * sy, fillPaint)
                // Belt knot & tails
                canvas.drawCircle(dir * 12f * sx, beltY, 8f * unitScale, fillPaint)
                strokePaint.strokeWidth = 5f * unitScale
                canvas.drawLine(dir * 12f * sx, beltY, dir * 24f * sx, beltY + 22f * sy, strokePaint)
                canvas.drawLine(dir * 12f * sx, beltY, dir * 4f * sx, beltY + 24f * sy, strokePaint)
                strokePaint.strokeWidth = 4.2f
            }
            FighterId.STEPH -> {
                // Robinson Crusoe ragged hem + Technician Toolbelt with wrench & screwdriver!
                val beltY = bottomY - 18f * sy
                fillPaint.color = Color.rgb(101, 67, 33)
                canvas.drawRect(-bottomW + 2f, beltY - 7f * sy, bottomW - 2f, beltY + 7f * sy, fillPaint)
                canvas.drawRect(-bottomW + 2f, beltY - 7f * sy, bottomW - 2f, beltY + 7f * sy, strokePaint)
                // Silver wrench hanging on belt
                fillPaint.color = Color.rgb(195, 205, 215)
                canvas.drawRect(-18f * sx, beltY, -10f * sx, beltY + 24f * sy, fillPaint)
                canvas.drawCircle(-14f * sx, beltY + 24f * sy, 7f * unitScale, fillPaint)
                // Yellow electrical tape roll
                fillPaint.color = Color.rgb(255, 214, 0)
                canvas.drawCircle(18f * sx, beltY + 8f * sy, 9f * unitScale, fillPaint)
                canvas.drawCircle(18f * sx, beltY + 8f * sy, 9f * unitScale, strokePaint)
            }
            FighterId.SIMONS -> {
                // Checkered shirt V-neck + blazer lapels
                fillPaint.color = Color.rgb(235, 235, 240)
                val vPath = Path().apply {
                    moveTo(-14f * sx, topY)
                    lineTo(14f * sx, topY)
                    lineTo(dir * 4f * sx, topY + 42f * sy)
                    close()
                }
                canvas.drawPath(vPath, fillPaint)
                canvas.drawPath(vPath, strokePaint)
            }
            FighterId.GUIGUI, FighterId.GREG -> {
                // Polo buttons
                fillPaint.color = Color.rgb(220, 225, 230)
                canvas.drawCircle(dir * 4f * sx, topY + 18f * sy, 3.5f * unitScale, fillPaint)
                canvas.drawCircle(dir * 4f * sx, topY + 32f * sy, 3.5f * unitScale, fillPaint)
            }
        }
    }

    private fun drawPizzaSlice(canvas: Canvas, hx: Float, hy: Float, dir: Float, unitScale: Float) {
        canvas.save()
        canvas.translate(hx + dir * 10f * unitScale, hy - 8f * unitScale)
        canvas.rotate(dir * -22f)
        val s = unitScale
        val slice = Path().apply {
            moveTo(-16f * s, -22f * s)
            lineTo(16f * s, -22f * s)
            lineTo(0f, 22f * s)
            close()
        }
        // Melted cheese triangle
        fillPaint.color = Color.rgb(255, 202, 40)
        canvas.drawPath(slice, fillPaint)
        canvas.drawPath(slice, strokePaint)
        // Crust
        fillPaint.color = Color.rgb(205, 133, 63)
        canvas.drawRect(-16f * s, -26f * s, 16f * s, -19f * s, fillPaint)
        canvas.drawRect(-16f * s, -26f * s, 16f * s, -19f * s, strokePaint)
        // Pepperoni
        fillPaint.color = Color.rgb(198, 40, 40)
        canvas.drawCircle(-4f * s, -10f * s, 4.5f * s, fillPaint)
        canvas.drawCircle(5f * s, -6f * s, 4f * s, fillPaint)
        canvas.drawCircle(0f, 5f * s, 4f * s, fillPaint)
        canvas.restore()
    }

    private fun drawWineBottle(canvas: Canvas, hx: Float, hy: Float, dir: Float, unitScale: Float) {
        canvas.save()
        canvas.translate(hx, hy - 14f * unitScale)
        canvas.rotate(-dir * 18f)
        val s = unitScale
        fillPaint.color = Color.rgb(27, 77, 38)
        canvas.drawRoundRect(RectF(-9f * s, -16f * s, 9f * s, 18f * s), 4f * s, 4f * s, fillPaint)
        canvas.drawRoundRect(RectF(-9f * s, -16f * s, 9f * s, 18f * s), 4f * s, 4f * s, strokePaint)
        canvas.drawRect(-4f * s, -30f * s, 4f * s, -15f * s, fillPaint)
        // Red label
        fillPaint.color = Color.rgb(183, 28, 28)
        canvas.drawRect(-8f * s, -6f * s, 8f * s, 8f * s, fillPaint)
        canvas.restore()
    }

    private fun drawWhiskyBottle(canvas: Canvas, hx: Float, hy: Float, dir: Float, unitScale: Float) {
        canvas.save()
        canvas.translate(hx, hy - 14f * unitScale)
        canvas.rotate(dir * 20f)
        val s = unitScale
        fillPaint.color = Color.rgb(217, 119, 6)
        canvas.drawRoundRect(RectF(-11f * s, -14f * s, 11f * s, 18f * s), 3f * s, 3f * s, fillPaint)
        canvas.drawRoundRect(RectF(-11f * s, -14f * s, 11f * s, 18f * s), 3f * s, 3f * s, strokePaint)
        canvas.drawRect(-4f * s, -26f * s, 4f * s, -13f * s, fillPaint)
        // Black Jack-style label
        fillPaint.color = Color.rgb(24, 24, 28)
        canvas.drawRect(-9f * s, -5f * s, 9f * s, 9f * s, fillPaint)
        canvas.restore()
    }

    private fun drawComicOverlays(
        canvas: Canvas,
        f: FighterState,
        headSize: Float,
        dir: Float,
        unitScale: Float
    ) {
        // 1. Protective gas/surgical mask when countering GuiGui's Mega Prout!
        if (f.maskTimer > 0f) {
            fillPaint.color = Color.rgb(224, 247, 250)
            val maskRect = RectF(-headSize * 0.28f, headSize * 0.04f, headSize * 0.28f, headSize * 0.34f)
            canvas.drawRoundRect(maskRect, 14f * unitScale, 14f * unitScale, fillPaint)
            strokePaint.color = Color.rgb(0, 151, 167)
            strokePaint.strokeWidth = 3.5f
            canvas.drawRoundRect(maskRect, 14f * unitScale, 14f * unitScale, strokePaint)
            // Elastic ear straps
            canvas.drawLine(-headSize * 0.28f, headSize * 0.10f, -headSize * 0.42f, headSize * 0.02f, strokePaint)
            canvas.drawLine(headSize * 0.28f, headSize * 0.10f, headSize * 0.42f, headSize * 0.02f, strokePaint)
            strokePaint.color = Color.rgb(18, 18, 22)
            strokePaint.strokeWidth = 4.2f
        }

        // 2. Greg anger vein during Hyper-Armor Furie
        if (f.hyperArmorTimer > 0f) {
            strokePaint.color = Color.rgb(229, 57, 53)
            strokePaint.strokeWidth = 4f
            val vx = dir * headSize * 0.18f
            val vy = -headSize * 0.24f
            canvas.drawLine(vx - 8f, vy - 4f, vx - 2f, vy - 2f, strokePaint)
            canvas.drawLine(vx - 2f, vy - 2f, vx - 4f, vy - 8f, strokePaint)
            canvas.drawLine(vx + 8f, vy + 4f, vx + 2f, vy + 2f, strokePaint)
            canvas.drawLine(vx + 2f, vy + 2f, vx + 4f, vy + 8f, strokePaint)
            strokePaint.color = Color.rgb(18, 18, 22)
            strokePaint.strokeWidth = 4.2f
        }

        // 3. Sleep Zzz floating when put to sleep by Christophe's dad jokes!
        if (f.sleepTimer > 0f) {
            textPaint.color = Color.rgb(129, 212, 250)
            textPaint.textSize = 26f * unitScale
            val floatOff = (f.animTime * 28f) % 24f
            canvas.drawText("Zzz...", dir * 24f * unitScale, -headSize * 0.52f - floatOff, textPaint)
        }

        // 4. Dizzy stars when stunned (Simons over-drinking or countered!)
        if (f.stunTimer > 0f) {
            textPaint.color = Color.rgb(255, 214, 0)
            textPaint.textSize = 24f * unitScale
            val orbit = sin(f.animTime * 10f) * 28f * unitScale
            canvas.drawText("★", orbit, -headSize * 0.55f, textPaint)
            canvas.drawText("★", -orbit, -headSize * 0.62f, textPaint)
        }
    }
}
