package hrln.interactive.phone2.designsystem.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import hrln.interactive.phone2.designsystem.LocalTilt
import hrln.interactive.phone2.designsystem.Phone2
import hrln.interactive.phone2.designsystem.Size
import hrln.interactive.phone2.designsystem.Spacing

/** What fills a bubble or sphere. */
sealed interface SphereFace {
    /** A full-bleed app icon (the adaptive icon's layers, already cropped to a square). */
    data class Icon(val bitmap: ImageBitmap) : SphereFace

    /** A white mdi glyph on a token gradient, as the design file draws it. */
    data class Glyph(val icon: ImageVector, val brush: Brush) : SphereFace

    /** A plain token gradient, like the pool table's cue ball. */
    data class Solid(val brush: Brush) : SphereFace
}

@Composable
private fun BoxScope.Face(face: SphereFace, d: Dp, glyphRatio: Float) {
    // With Tilt shine on, the face rolls a little under the glass, against the reflection
    Box(Modifier.matchParentSize().faceRoll(LocalTilt.current)) {
        when (face) {
            is SphereFace.Icon -> Image(
                face.bitmap, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
                filterQuality = FilterQuality.Medium,
            )
            is SphereFace.Glyph -> {
                Box(Modifier.matchParentSize().background(face.brush))
                Glyph(face.icon, vita.rim, d * glyphRatio, Modifier.align(Alignment.Center))
            }
            is SphereFace.Solid -> Box(Modifier.matchParentSize().background(face.brush))
        }
    }
}

/**
 * The Vita bubble (Components › Bubble): an 84 glossy sphere with a 3 px white rim, the
 * crescent gloss and bottom bounce light. States: default, [badge] count, [isNew] tag, [selected]
 * focus ring. Pressing scales it to `motion/pressedScale/bubble` on the bouncy spring; a changing
 * badge count rolls and the badge itself pops in and out on the same spring.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Bubble(
    face: SphereFace,
    modifier: Modifier = Modifier,
    badge: Int = 0,
    isNew: Boolean = false,
    selected: Boolean = false,
    contentDescription: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit = {},
) {
    val d = Size.bubble
    val motion = Phone2.motion
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) motion.pressedScale.bubble else 1f,
        motion.spring.bouncy.spec(),
        label = "bubble press",
    )
    val ring by animateFloatAsState(if (selected) 1f else 0f, motion.spring.bouncy.spec(), label = "bubble ring")

    Box(
        modifier
            .requiredSize(d)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .combinedClickable(
                interactionSource = interaction, indication = null,
                onClickLabel = contentDescription, onLongClick = onLongClick, onClick = onClick,
            ),
    ) {
        // Selected: 3 px accent ring 7 out from the rim, with a glow
        if (ring > 0f) {
            val ringShape = CircleShape
            Box(
                Modifier
                    .align(Alignment.Center)
                    .requiredSize(d + Size.focusGap * 2)
                    .graphicsLayer {
                        alpha = ring; scaleX = 0.9f + 0.1f * ring; scaleY = scaleX
                        compositingStrategy = CompositingStrategy.ModulateAlpha // keeps the glow unclipped
                    }
                    .dropShadow(ringShape, Shadow(radius = Spacing.s16, color = vita.shadow.focus))
                    .border(Size.focusRing, vita.accent, ringShape),
            )
        }
        BubbleGlass(face, Modifier.fillMaxSize())
        // Badge: 26 at x d−24, y −2
        AnimatedVisibility(
            visible = badge > 0,
            modifier = Modifier.align(Alignment.TopEnd).offset(Spacing.s2, -Spacing.s2),
            enter = scaleIn(motion.spring.bouncy.spec()) + fadeIn(motion.tween(motion.duration.short)),
            exit = scaleOut(motion.tween(motion.duration.short)) + fadeOut(motion.tween(motion.duration.short)),
        ) { Badge(badge) }
        if (isNew) {
            NewTag(Modifier.align(Alignment.BottomCenter).offset(y = Spacing.s8))
        }
    }
}

/** The bubble's glass sphere itself, without its states or touch handling. */
@Composable
private fun BubbleGlass(face: SphereFace, modifier: Modifier) {
    val d = Size.bubble
    val colors = vita
    Box(
        modifier
            .drawWithCache {
                val radius = size.minDimension / 2f
                val shadowCenter = Offset(size.width / 2f, size.height / 2f + radius / 8f)
                val shadow = Brush.radialGradient(
                    0.00f to colors.shadow.bubble,
                    0.72f to colors.shadow.bubble,
                    1.00f to Color.Transparent,
                    center = shadowCenter,
                    radius = radius * 1.20f,
                )
                onDrawWithContent {
                    drawCircle(shadow, radius * 1.20f, shadowCenter)
                    drawContent()
                }
            }
            .clip(CircleShape)
            .drawWithCache {
                // Keep the anti-aliased rim inside the clip, even at one pixel per dp.
                val width = Size.bubbleRim.toPx().coerceAtLeast(2f)
                val radius = size.minDimension / 2f - width / 2f - 0.5f
                val lights = Brush.verticalGradient(
                    0.20f to Color.Transparent,
                    0.85f to colors.light.core.copy(alpha = colors.light.core.alpha * 0.35f),
                    1.00f to colors.light.bounce,
                )
                onDrawWithContent {
                    drawContent()
                    drawRect(lights)
                    drawCircle(colors.rim, radius = radius, style = Stroke(width))
                }
            },
    ) {
        Face(face, d, glyphRatio = 0.48f)
        Box(Modifier.matchParentSize().tiltGloss(colors.gloss, colors.rim, colors.light.core, LocalTilt.current))
    }
}

/**
 * A pool ball (design/specs/pool.md › Balls), at bubble size for the table to move and scale with a
 * graphics layer. No rim: the face is the ball's paint. Lit like a phenolic ball under the table
 * lamp: shaded towards its edges, a crisp lamp specular in a soft sheen, and green bounce light
 * from the felt along its bottom. With Tilt shine the light slides as you tilt. No touch handling;
 * the table draws its shadow on the cloth.
 */
@Composable
fun PoolBall(face: SphereFace, modifier: Modifier = Modifier) {
    val d = Size.bubble
    val tilt = LocalTilt.current
    val bounce = Phone2.pool.cushionEdge
    Box(modifier.requiredSize(d).clip(CircleShape)) {
        Face(face, d, glyphRatio = 0.48f)
        Box(Modifier.matchParentSize().ballLight(tilt, bounce))
    }
}

/** The ball's lighting, drawn over its face (see [PoolBall]). */
private fun Modifier.ballLight(tilt: hrln.interactive.phone2.designsystem.Tilt?, bounce: androidx.compose.ui.graphics.Color): Modifier =
    drawBehind {
        val w = size.width
        val h = tilt?.highlight ?: androidx.compose.ui.geometry.Offset.Zero
        val black = androidx.compose.ui.graphics.Color.Black
        val white = androidx.compose.ui.graphics.Color.White
        val light = androidx.compose.ui.geometry.Offset(w * (0.36f + h.x * 0.1f), w * (0.3f + h.y * 0.1f))
        // Form shading: the far side of the sphere turns away from the lamp
        drawRect(Brush.radialGradient(0f to black.copy(alpha = 0f), 0.42f to black.copy(alpha = 0f), 0.78f to black.copy(alpha = 0.3f), 1f to black.copy(alpha = 0.62f), center = light, radius = w * 0.98f))
        // Edge falloff all round (a sphere's silhouette is always darker)
        val mid = androidx.compose.ui.geometry.Offset(w / 2, w / 2)
        drawRect(Brush.radialGradient(0.78f to black.copy(alpha = 0f), 1f to black.copy(alpha = 0.38f), center = mid, radius = w / 2))
        // Felt bounce along the bottom
        drawRect(Brush.radialGradient(0f to bounce.copy(alpha = 0.42f), 1f to bounce.copy(alpha = 0f), center = androidx.compose.ui.geometry.Offset(w / 2, w * 1.04f), radius = w * 0.42f))
        // Broad sheen, then the lamp's hot spot, and a faint second reflection low on the far side
        drawRect(Brush.radialGradient(0f to white.copy(alpha = 0.38f), 1f to white.copy(alpha = 0f), center = light, radius = w * 0.4f))
        drawCircle(Brush.radialGradient(0f to white, 0.45f to white.copy(alpha = 0.92f), 1f to white.copy(alpha = 0f), center = light, radius = w * 0.1f), w * 0.1f, light)
        val low = androidx.compose.ui.geometry.Offset(w * (0.7f - h.x * 0.06f), w * (0.8f - h.y * 0.06f))
        drawCircle(Brush.radialGradient(0f to white.copy(alpha = 0.22f), 1f to white.copy(alpha = 0f), center = low, radius = w * 0.11f), w * 0.11f, low)
    }

/** The unread count bubble: `vita/badge` gradient, white rim, the number rolls when it changes. */
@Composable
fun Badge(count: Int, modifier: Modifier = Modifier) {
    val motion = Phone2.motion
    val shape = CircleShape
    Box(
        modifier
            .defaultMinSize(Size.badge, Size.badge)
            .dropShadow(shape, Shadow(radius = Spacing.s6, color = vita.shadow.badge, offset = down(Spacing.s2)))
            .background(vita.badge.brush, shape)
            .border(Size.badgeRim, vita.rim, shape)
            .padding(horizontal = Spacing.s6),
        contentAlignment = Alignment.Center,
    ) {
        RollingCount(count, Phone2.type.vita.badge.copy(color = vita.rim))
    }
}

/** A number that rolls up when it grows and down when it shrinks (bouncy spring). */
@Composable
fun RollingCount(count: Int, style: androidx.compose.ui.text.TextStyle, modifier: Modifier = Modifier) {
    val motion = Phone2.motion
    AnimatedContent(
        targetState = count,
        modifier = modifier,
        transitionSpec = {
            val up = targetState > initialState
            (slideInVertically(motion.spring.bouncy.spec()) { if (up) it else -it } + fadeIn(motion.tween(motion.duration.short)))
                .togetherWith(slideOutVertically(motion.tween(motion.duration.short)) { if (up) -it else it } + fadeOut(motion.tween(motion.duration.short)))
        },
        label = "count",
    ) { BasicText(it.toString(), style = style) }
}

/** The blue "NEW" tag for newly installed apps (44 × 20). */
@Composable
fun NewTag(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(Size.tagHeight / 2)
    Box(
        modifier
            .size(Size.tagWidth, Size.tagHeight)
            .dropShadow(shape, Shadow(radius = Spacing.s6, color = vita.shadow.badge, offset = down(Spacing.s2)))
            .background(vita.badge.brush, shape)
            .border(Size.rimThin * 1.5f, vita.rim, shape),
        contentAlignment = Alignment.Center,
    ) { BasicText("NEW", style = Phone2.type.vita.tag.copy(color = vita.rim)) }
}

/**
 * Inline sphere (Components › Sphere): 28–52, 1.5–2 px rim, lit from the top. Used in
 * notification rows, search pills, the top hit and the Now Playing strip.
 */
@Composable
fun Sphere(face: SphereFace, size: Dp, modifier: Modifier = Modifier, drop: androidx.compose.ui.graphics.Color = vita.shadow.bubble) {
    Box(
        modifier
            .size(size)
            .dropShadow(CircleShape, Shadow(radius = size / 5, color = drop, offset = down(size / 12)))
            .clip(CircleShape)
            .background(vita.rim),
    ) {
        Face(face, size, glyphRatio = 0.5f)
        Box(Modifier.matchParentSize().smallSphereLights(size, vita))
        LocalTilt.current?.let { Box(Modifier.matchParentSize().tiltSpot(vita.rim, vita.light.core, it)) }
        Box(Modifier.matchParentSize().border(if (size >= Size.pillSmall) Spacing.s2 else Size.rimThin * 1.5f, vita.rim, CircleShape))
    }
}

/** The Ask orb: a sphere on `vita/orb` with the sparkle glyph. */
@Composable
fun Orb(size: Dp, modifier: Modifier = Modifier) {
    Sphere(SphereFace.Glyph(Mdi.creation, vita.orb.brush), size, modifier, drop = vita.shadow.badge)
}

/** An ellipse filling its bounds. */
internal val OvalShape = GenericShape { size, _ -> addOval(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height)) }
