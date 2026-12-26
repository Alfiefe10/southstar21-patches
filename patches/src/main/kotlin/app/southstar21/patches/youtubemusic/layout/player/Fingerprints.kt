package app.southstar21.patches.youtubemusic.layout.player

import app.morphe.patcher.Fingerprint
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal const val WATCH_WHILE_LAYOUT = "Lcom/google/android/apps/youtube/music/watchpage/ui/WatchWhileLayout;"
internal const val TIME_BAR = "Lcom/google/android/apps/youtube/music/watchpage/MusicPlaybackControlsTimeBar;"

/** The time bar's setup of one of its time text paints: (paint, color, alignRight). Private in 9.35.54. */
internal object TimeBarTextPaintFingerprint : Fingerprint(
    definingClass = TIME_BAR,
    returnType = "V",
    parameters = listOf("Landroid/graphics/Paint;", "I", "Z"),
)

/** The time bar's height animator's constructor: (time bar, resting height, dragging height). */
internal fun isTimeBarHeightsInit(instruction: Instruction): Boolean {
    val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference ?: return false
    return instruction.opcode == Opcode.INVOKE_DIRECT && reference.name == "<init>" &&
        reference.parameterTypes.map { it.toString() } == listOf(TIME_BAR, "I", "I")
}

/**
 * The player controls' setup of the time bar once they're inflated: the one place that builds the
 * seek bar's height animator in 9.51.51.
 */
internal object TimeBarHeightsFingerprint : Fingerprint(
    definingClass = "Lcom/google/android/apps/youtube/music/watchpage/MusicPlaybackControls;",
    name = "onFinishInflate",
    returnType = "V",
    parameters = listOf(),
    custom = { method, _ -> method.implementation?.instructions?.any(::isTimeBarHeightsInit) == true },
)

/**
 * The same constructor in 9.35.54, with how long the bar takes to grow last: (time bar, resting
 * height, dragging height, duration).
 */
internal fun isStyledTimeBarHeightsInit(instruction: Instruction): Boolean {
    val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference ?: return false
    return instruction.opcode == Opcode.INVOKE_DIRECT && reference.name == "<init>" &&
        reference.parameterTypes.map { it.toString() } == listOf(TIME_BAR, "I", "I", "I")
}

/**
 * The time bar's own setup of its height animator in 9.35.54, which draws the seek bar in one of
 * two styles: growing while dragged, as in 9.51.51, or plain, 2 dp high with a round handle (the
 * heights are the handle's then).
 */
internal object StyledTimeBarHeightsFingerprint : Fingerprint(
    definingClass = TIME_BAR,
    returnType = "V",
    parameters = listOf(),
    custom = { method, _ -> method.implementation?.instructions?.any(::isStyledTimeBarHeightsInit) == true },
)

/** The time bar's onMeasure, which lays out 9.35.54's plain seek bar 2 dp high. */
internal object TimeBarMeasureFingerprint : Fingerprint(
    definingClass = TIME_BAR,
    name = "onMeasure",
    returnType = "V",
    parameters = listOf("I", "I"),
)

/**
 * WatchWhileLayout's method that moves the player to a new state (an enum: DISMISSED,
 * MINIMIZED, MAXIMIZED_NOW_PLAYING...). Its only public method taking just one object, the state.
 */
internal object PlayerStateFingerprint : Fingerprint(
    definingClass = WATCH_WHILE_LAYOUT,
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    custom = { method, _ ->
        val parameters = method.parameterTypes.map { it.toString() }
        parameters.size == 1 && parameters[0].startsWith("L") &&
            !parameters[0].startsWith("Landroid/") && !parameters[0].startsWith("Ljava/")
    },
)

/** WatchWhileLayout's own dispatchTouchEvent, which 9.35.54 doesn't have. */
internal object WatchWhileLayoutTouchFingerprint : Fingerprint(
    definingClass = WATCH_WHILE_LAYOUT,
    name = "dispatchTouchEvent",
    returnType = "Z",
    parameters = listOf("Landroid/view/MotionEvent;"),
)

/**
 * The Litho text component: its constructor names it. Its methods build the text it shows
 * with one static call, given the conversion context (which holds the component's path).
 */
internal object TextComponentFingerprint : Fingerprint(
    name = "<init>",
    strings = listOf("TextComponent"),
)

/**
 * The Elements converter that applies a component's layout style from YouTube Music's server
 * data (sizes, minimum sizes, margins, padding, flex): (component context, conversion context,
 * String, ?, style, node holder, ?), without the fourth in 9.35.54. The style is the only Object.
 */
internal object LayoutStyleFingerprint : Fingerprint(
    returnType = "V",
    custom = { method, classDef ->
        val parameters = method.parameterTypes.map { it.toString() }
        parameters.size in 6..7 && parameters[2] == "Ljava/lang/String;" &&
            parameters.indexOf("Ljava/lang/Object;") == parameters.size - 3 &&
            classDef.methods.any { it.parameterTypes.size == 2 && it.parameterTypes[0] == "F" && it.parameterTypes[1] == "Landroid/util/DisplayMetrics;" }
    },
)

/**
 * A call setting a track's volume: AudioTrack.setVolume, or the static (AudioTrack, float) call
 * Morphe Patches' Sonos Cast puts in its place.
 */
internal fun isTrackVolumeCall(instruction: Instruction): Boolean {
    val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference ?: return false
    return when (instruction.opcode) {
        Opcode.INVOKE_VIRTUAL ->
            reference.definingClass == "Landroid/media/AudioTrack;" && reference.name == "setVolume"

        Opcode.INVOKE_STATIC ->
            reference.name == "setVolume" &&
                reference.parameterTypes.map { it.toString() } == listOf("Landroid/media/AudioTrack;", "F")

        else -> false
    }
}

/**
 * Media3's audio sink setting its track's volume (setVolumeInternal): the one method of the app
 * with no parameters that sets an AudioTrack's volume. Extension classes (ours and Morphe
 * Patches') are left out: some set a track's volume too.
 */
internal object AudioSinkVolumeFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(),
    custom = { method, classDef ->
        !classDef.type.startsWith("Lapp/") &&
            method.implementation?.instructions?.any(::isTrackVolumeCall) == true
    },
)

/**
 * The Elements step that converts an element's children (for every kind of component, lists
 * included), one child by index: private, returning the list, with the children list and a
 * flag last. It shuffles the order it converts them in, so it calls Collections.shuffle, and
 * starts its result with Collections.nCopies.
 */
internal object ChildrenConverterFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PRIVATE, AccessFlags.FINAL),
    returnType = "Ljava/util/List;",
    custom = { method, _ ->
        val parameters = method.parameterTypes.map { it.toString() }
        val calls = method.implementation?.instructions?.mapNotNull {
            ((it as? ReferenceInstruction)?.reference as? MethodReference)
        }.orEmpty()
        parameters.size == 6 && parameters[4] == "Ljava/util/List;" && parameters[5] == "Z" &&
            calls.any { it.definingClass == "Ljava/util/Collections;" && it.name == "shuffle" } &&
            calls.any { it.definingClass == "Ljava/util/Collections;" && it.name == "nCopies" }
    },
)
