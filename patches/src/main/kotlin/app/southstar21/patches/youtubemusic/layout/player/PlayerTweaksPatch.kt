package app.southstar21.patches.youtubemusic.layout.player

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.addMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.southstar21.patches.youtubemusic.misc.extension.youTubeMusicPatch
import app.southstar21.patches.youtubemusic.misc.extension.youTubeMusicSharedExtensionPatch
import app.southstar21.patches.youtubemusic.misc.litho.ElementEncodeFingerprint
import app.southstar21.patches.youtubemusic.misc.litho.youTubeMusicComponentFilterPatch
import app.southstar21.util.extensionMethod
import app.southstar21.util.markExtensionIncluded
import app.southstar21.util.optionalHook
import app.southstar21.util.reportHook
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.formats.Instruction35c
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val EXTENSION_CLASS =
    "Lapp/southstar21/extension/youtubemusic/player/PlayerTweaksPatch;"
private const val BUTTONS_CLASS =
    "Lapp/southstar21/extension/youtubemusic/player/ButtonOrder;"
private const val FADE_CLASS =
    "Lapp/southstar21/extension/youtubemusic/player/PlayerFade;"
private const val PATCH_NAME = "Player tweaks"

/**
 * How many (check, size) getter pairs the layout style reads: 7 in YouTube Music 9.35.54, and one
 * more after them in 9.51.51, whose last pair has a type of its own in 9.35.54. The button sizes go
 * by position among the first 7, so with any other count they're left alone rather than picking
 * getters that may have moved.
 */
private val LAYOUT_STYLE_SIZED_GETTERS = 7..8

@Suppress("unused")
val youTubeMusicPlayerTweaksPatch = youTubeMusicPatch(
    name = PATCH_NAME,
    description = "Adds player options to the southstar21 Patches menu in the top bar: the buttons under the " +
        "song with only their icons, without dislike or in your own order, hiding or resizing the album art in the player and the mini player, " +
        "a thicker seek bar with bigger or bold times under it, fading songs in and out, the player staying open when you start " +
        "a mix from it, and " +
        "seeking from the mini player.",
    default = false,
) {
    // The component filter hides the dislike button.
    dependsOn(youTubeMusicSharedExtensionPatch, youTubeMusicComponentFilterPatch)

    execute {
        // Every feature hooks on its own: one that doesn't match this build is reported missing
        // and left out, and the rest of the player options still apply. Each one finds all it
        // needs before it changes anything, so a miss leaves no half-made hook behind.

        // The times' text size, once YouTube Music has set up the paint.
        optionalHook(PATCH_NAME, "time text") {
            TimeBarTextPaintFingerprint.method.apply {
                val returns = instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }.map { it.index }
                if (returns.isEmpty()) throw PatchException("Couldn't find where the time's paint is set up")
                returns.asReversed().forEach { index ->
                    addInstructions(
                        index,
                        "invoke-static/range { p1 .. p1 }, $EXTENSION_CLASS->timeTextPaint(Landroid/graphics/Paint;)V",
                    )
                }
            }
        }

        // The seek bar's thickness. The bar grows while dragged, between two heights that an
        // animator gets when the bar is set up: both go through the extension, which also builds
        // a new animator when the setting changes. In 9.51.51 the player controls set the bar up.
        val timeBarSetsHeights = StyledTimeBarHeightsFingerprint.methodOrNull != null
        optionalHook(PATCH_NAME, "seek bar") {
            if (timeBarSetsHeights) {
                hookStyledSeekBar()
                return@optionalHook
            }
            val controls = TimeBarHeightsFingerprint.method
            val index = controls.instructions.indexOfFirst(::isTimeBarHeightsInit)
            val init = controls.getInstruction<Instruction35c>(index)
            val animator = init.registerC
            val bar = init.registerD
            val resting = init.registerE
            val dragging = init.registerF
            if (listOf(bar, resting, dragging).any { it > 15 }) {
                throw PatchException("Unexpected registers for the seek bar's heights")
            }
            // Where the bar keeps its animator: the field it's put in right after.
            val field = controls.instructions.getOrNull(index + 1)?.takeIf {
                it.opcode == Opcode.IPUT_OBJECT && (it as TwoRegisterInstruction).registerA == animator &&
                    it.registerB == bar
            }?.let { (it as ReferenceInstruction).reference as FieldReference }
                ?: throw PatchException("Couldn't find the seek bar's height animator")
            val initReference = init.reference as MethodReference
            // Its last parameter is only there for its register.
            val setUpBridge = extensionMethod(
                EXTENSION_CLASS,
                "seekBarSetUp",
                "V",
                listOf("Landroid/view/View;", "I", "I", "Ljava/lang/Object;"),
            ).method

            controls.addInstructions(
                index,
                """
                    invoke-static { v$resting }, $EXTENSION_CLASS->seekBarResting(I)I
                    move-result v$resting
                    invoke-static { v$dragging }, $EXTENSION_CLASS->seekBarDragging(I)I
                    move-result v$dragging
                """,
            )
            setUpBridge.addInstructions(
                0,
                """
                    check-cast p0, $TIME_BAR
                    new-instance p3, ${initReference.definingClass}
                    invoke-direct { p3, p0, p1, p2 }, $initReference
                    iput-object p3, p0, $field
                    return-void
                """,
            )
        }

        // In 9.35.54's plain style the bar is laid out 2 dp high (twice the density) in onMeasure.
        // The other style jumps past the hook, to the code after it.
        if (timeBarSetsHeights) {
            optionalHook(PATCH_NAME, "plain seek bar") {
                TimeBarMeasureFingerprint.method.apply {
                    val index = instructions.indexOfFirst { it.opcode == Opcode.FLOAT_TO_INT }
                    if (index < 1 || instructions[index - 1].opcode != Opcode.ADD_FLOAT_2ADDR) {
                        throw PatchException("Couldn't find the plain seek bar's height")
                    }
                    val height = getInstruction<OneRegisterInstruction>(index).registerA
                    addInstructions(
                        index + 1,
                        """
                            invoke-static/range { v$height .. v$height }, $EXTENSION_CLASS->seekBarPlain(I)I
                            move-result v$height
                        """,
                    )
                }
            }
        }

        // Every player state change asks the extension first; it may keep the player open.
        optionalHook(PATCH_NAME, "player state") {
            PlayerStateFingerprint.method.apply {
                // The hook uses v0, which must not be one of the parameters (this and the state).
                if (implementation!!.registerCount - parameters.size - 1 < 1) {
                    throw PatchException("No free register for the player state")
                }
                val first = implementation!!.instructions.first()
                addInstructions(
                    0,
                    """
                        invoke-static/range { p1 .. p1 }, $EXTENSION_CLASS->allowPlayerState(Ljava/lang/Object;)Z
                        move-result v0
                        if-nez v0, :allowed
                        return-void
                    """,
                    ExternalLabel("allowed", first),
                )
            }
        }

        // Touches on the main layout, to notice taps on the buttons under the song, and to
        // seek with a drag along the mini player's progress line (those touches the extension
        // keeps: the layout reports them handled without passing them on). 9.35.54's layout has
        // no dispatchTouchEvent of its own, so it gets one that asks the extension.
        optionalHook(PATCH_NAME, "player touches") {
            val dispatchTouch = WatchWhileLayoutTouchFingerprint.methodOrNull
            if (dispatchTouch == null) {
                val layout = mutableClassDefBy(WATCH_WHILE_LAYOUT)
                layout.addMethod(
                    name = "dispatchTouchEvent",
                    returnType = "Z",
                    parameters = listOf("Landroid/view/MotionEvent;"),
                    smali = """
                        invoke-static { p1 }, $EXTENSION_CLASS->onPlayerTouch(Landroid/view/MotionEvent;)Z
                        move-result v0
                        if-nez v0, :kept
                        invoke-super { p0, p1 }, ${layout.superclass}->dispatchTouchEvent(Landroid/view/MotionEvent;)Z
                        move-result v0
                        :kept
                        return v0
                    """,
                )
                return@optionalHook
            }
            dispatchTouch.apply {
                // The hook uses v0, which must not be one of the parameters (this and the event).
                if (implementation!!.registerCount - parameters.size - 1 < 1) {
                    throw PatchException("No free register for the layout's touches")
                }
                val first = implementation!!.instructions.first()
                addInstructions(
                    0,
                    """
                        invoke-static/range { p1 .. p1 }, $EXTENSION_CLASS->onPlayerTouch(Landroid/view/MotionEvent;)Z
                        move-result v0
                        if-eqz v0, :pass
                        return v0
                    """,
                    ExternalLabel("pass", first),
                )
            }
        }

        // The labels of the buttons under the song: every text a Litho text component builds
        // goes through the extension, with the component's context set just before.
        optionalHook(PATCH_NAME, "button labels") {
            var textCalls = 0
            mutableClassDefBy(TextComponentFingerprint.originalClassDef).methods.forEach { method ->
                val calls = method.instructions.withIndex().filter { (_, instruction) ->
                    val ref = (instruction as? ReferenceInstruction)?.reference as? MethodReference
                    (instruction.opcode == Opcode.INVOKE_STATIC || instruction.opcode == Opcode.INVOKE_STATIC_RANGE) &&
                        ref != null && ref.returnType == "Ljava/lang/CharSequence;" && ref.parameterTypes.size >= 10
                }.map { it.index }
                calls.asReversed().forEach { index ->
                    val call = method.instructions[index]
                    val moveResult = method.instructions.getOrNull(index + 1)
                    if (moveResult?.opcode != Opcode.MOVE_RESULT_OBJECT) return@forEach
                    val context = when (call) {
                        is RegisterRangeInstruction -> call.startRegister
                        is Instruction35c -> call.registerC
                        else -> return@forEach
                    }
                    val text = (moveResult as OneRegisterInstruction).registerA
                    method.addInstructions(
                        index + 2,
                        """
                            invoke-static/range { v$text .. v$text }, $EXTENSION_CLASS->lithoText(Ljava/lang/CharSequence;)Ljava/lang/CharSequence;
                            move-result-object v$text
                        """,
                    )
                    method.addInstructions(
                        index,
                        "invoke-static/range { v$context .. v$context }, $EXTENSION_CLASS->lithoTextContext(Ljava/lang/Object;)V",
                    )
                    textCalls++
                }
            }
            if (textCalls == 0) throw PatchException("Couldn't find where Litho texts are built")
        }

        // The buttons' layout from the server: the extension leaves out the labels' style (their
        // margin) and the buttons' minimum width, and gives the like button's animation the
        // other icons' size. The style's getters are obfuscated, but read in a fixed order: a
        // check then its size, for the flex basis, the width, the height, the maximum width and
        // height, then the minimum width.
        var buttonSizesReported = false
        optionalHook(PATCH_NAME, "layout style") {
            LayoutStyleFingerprint.method.apply {
                val style = parameterTypes.indexOfFirst { it.toString() == "Ljava/lang/Object;" }
                // The style is cast first. Its sizes are interfaces with getters too in 9.35.54:
                // only the style's own count.
                val styleType = instructions.firstOrNull { it.opcode == Opcode.CHECK_CAST }
                    ?.let { ((it as ReferenceInstruction).reference as TypeReference).type }
                    ?: throw PatchException("Couldn't find the layout style's type")
                val getters = instructions.mapNotNull { instruction ->
                    ((instruction as? ReferenceInstruction)?.reference as? MethodReference)?.takeIf {
                        instruction.opcode == Opcode.INVOKE_INTERFACE && it.definingClass == styleType &&
                            it.parameterTypes.isEmpty()
                    }
                }.distinctBy { it.name }
                val sizeType = getters.firstOrNull { it.returnType.startsWith("L") }?.returnType
                val sizes = getters.zipWithNext().filter { (check, size) ->
                    check.returnType == "Z" && size.returnType == sizeType
                }

                // The button order sets a moved button's start and end margins once its style is
                // applied: through the node the style is applied to, and its method setting a margin
                // in dp at an edge (the one of its two (int, float) methods that calls its own
                // (int, int) one).
                val nodeHolder = parameterTypes[style + 1].toString()
                val nodeGetter = classDefBy(nodeHolder).methods.single {
                    it.parameterTypes.isEmpty() && it.returnType.startsWith("L") &&
                        it.returnType != "Ljava/lang/Object;"
                }
                val nodeType = nodeGetter.returnType
                val marginDp = classDefBy(nodeType).methods.single { method ->
                    method.parameterTypes.map { it.toString() } == listOf("I", "F") && method.returnType == "V" &&
                        method.implementation?.instructions?.any {
                            val ref = (it as? ReferenceInstruction)?.reference as? MethodReference
                            ref != null && ref.definingClass == nodeType &&
                                ref.parameterTypes.map { type -> type.toString() } == listOf("I", "I")
                        } == true
                }
                val ends = instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }.map { it.index }
                if (ends.isEmpty()) throw PatchException("Couldn't find where the layout style is done")
                val gettersStub = extensionMethod(EXTENSION_CLASS, "layoutStyleGetters", "Ljava/lang/String;").method
                val marginStub = extensionMethod(BUTTONS_CLASS, "margin", "V", listOf("Ljava/lang/Object;", "I", "F")).method

                // Without the expected layout, the labels still go and the buttons keep their sizes.
                val sizesFound = sizes.size in LAYOUT_STYLE_SIZED_GETTERS
                reportHook(
                    PATCH_NAME,
                    "button sizes",
                    sizesFound,
                    "${sizes.size} sized getters, ${LAYOUT_STYLE_SIZED_GETTERS.first} or ${LAYOUT_STYLE_SIZED_GETTERS.last} expected",
                )
                buttonSizesReported = true
                val names = if (sizesFound) {
                    listOf(sizes[1].first, sizes[1].second, sizes[2].first, sizes[2].second, sizes[5].first)
                        .joinToString(",") { it.name }
                } else {
                    ""
                }
                gettersStub.addInstructions(
                    0,
                    """
                        const-string v0, "$names"
                        return-object v0
                    """,
                )
                marginStub.addInstructions(
                    0,
                    """
                        check-cast p0, $nodeHolder
                        invoke-interface { p0 }, $nodeGetter
                        move-result-object p0
                        invoke-virtual { p0, p1, p2 }, $marginDp
                        return-void
                    """,
                )
                // Jumps to a return land on the new first instruction.
                ends.asReversed().forEach { end ->
                    replaceInstruction(end, "invoke-static { }, $BUTTONS_CLASS->styled()V")
                    addInstruction(end + 1, "return-void")
                }

                val first = implementation!!.instructions.first()
                addInstructions(
                    0,
                    """
                        invoke-static/range { p2 .. p2 }, $EXTENSION_CLASS->lithoTextContext(Ljava/lang/Object;)V
                        invoke-static/range { p${style + 1} .. p${style + 2} }, $EXTENSION_CLASS->layoutStyle(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
                        move-result-object p${style + 1}
                        if-nez p${style + 1}, :apply
                        return-void
                    """,
                    ExternalLabel("apply", first),
                )
            }
        }
        if (!buttonSizesReported) reportHook(PATCH_NAME, "button sizes", false, "no layout style")

        // The buttons' order: as Elements converts the bar's children, each one it reads by index
        // goes through the extension, which may hand it another child's index. The slot the
        // result goes in doesn't change, so the bar shows them in the extension's order.
        optionalHook(PATCH_NAME, "button order") {
            ChildrenConverterFingerprint.method.apply {
                val elementType = parameterTypes[2].toString()
                val element = classDefBy(elementType)
                val count = element.methods.single { it.parameterTypes.isEmpty() && it.returnType == "I" }
                val childAt = element.methods.single {
                    it.parameterTypes.map { type -> type.toString() } == listOf("I") && it.returnType == elementType
                }
                val index = instructions.indexOfFirst {
                    it.opcode == Opcode.INVOKE_INTERFACE &&
                        ((it as ReferenceInstruction).reference as MethodReference).name == childAt.name &&
                        (it.reference as MethodReference).definingClass == elementType
                }
                if (index < 0) throw PatchException("Couldn't find where children are read")
                val call = instructions[index] as Instruction35c
                if (call.registerC > 15 || call.registerD > 15) throw PatchException("Unexpected registers for children")
                // Once it's read, the index goes back to the slot's, so the child is converted as the
                // one in that slot.
                val result = instructions[index + 1]
                if (result.opcode != Opcode.MOVE_RESULT_OBJECT ||
                    (result as OneRegisterInstruction).registerA in listOf(call.registerC, call.registerD)
                ) {
                    throw PatchException("Unexpected read of children")
                }
                // The step converting each child: notes which slot a bar button is converted for.
                val convert = instructions.mapNotNull { (it as? ReferenceInstruction)?.reference as? MethodReference }
                    .firstOrNull {
                        it.definingClass == definingClass && it.parameterTypes.size == 8 &&
                            it.parameterTypes[2].toString() == elementType
                    } ?: throw PatchException("Couldn't find the child conversion")
                val convertMethod = mutableClassDefBy(definingClass).methods.single {
                    it.name == convert.name && it.parameterTypes == convert.parameterTypes
                }
                // Bridges for the extension to read an element's children and their data.
                val encode = ElementEncodeFingerprint.method
                val childCountStub = extensionMethod(BUTTONS_CLASS, "childCount", "I", listOf("Ljava/lang/Object;")).method
                val childStub = extensionMethod(BUTTONS_CLASS, "child", "Ljava/lang/Object;", listOf("Ljava/lang/Object;", "I")).method
                val bytesStub = extensionMethod(BUTTONS_CLASS, "bytes", "[B", listOf("Ljava/lang/Object;")).method

                addInstructions(
                    index + 2,
                    """
                        invoke-static { v${call.registerC}, v${call.registerD} }, $BUTTONS_CLASS->slotIndex(Ljava/lang/Object;I)I
                        move-result v${call.registerD}
                    """,
                )
                addInstructions(
                    index,
                    """
                        invoke-static { v${call.registerC}, v${call.registerD} }, $BUTTONS_CLASS->childIndex(Ljava/lang/Object;I)I
                        move-result v${call.registerD}
                    """,
                )
                addInstructions(
                    0,
                    "invoke-static/range { p2 .. p3 }, $BUTTONS_CLASS->prepare(Ljava/lang/Object;Ljava/lang/Object;)V",
                )
                convertMethod.addInstructions(
                    0,
                    "invoke-static/range { p3 .. p3 }, $BUTTONS_CLASS->converting(Ljava/lang/Object;)V",
                )
                childCountStub.addInstructions(
                    0,
                    """
                        check-cast p0, $elementType
                        invoke-interface { p0 }, $count
                        move-result p0
                        return p0
                    """,
                )
                childStub.addInstructions(
                    0,
                    """
                        check-cast p0, $elementType
                        invoke-interface { p0, p1 }, $childAt
                        move-result-object p0
                        return-object p0
                    """,
                )
                bytesStub.addInstructions(
                    0,
                    """
                        check-cast p0, ${encode.definingClass}
                        invoke-virtual { p0 }, $encode
                        move-result-object p0
                        return-object p0
                    """,
                )
            }
        }

        // The fades: the extension is handed the audio output's track whenever the output sets its
        // volume, and fades it with a volume shaper of its own, which scales whatever volume the
        // track gets (from YouTube Music or another patch). The hook goes first in the method and
        // leaves the volume call and the reads before it alone: Morphe Patches' Smart loudness
        // control finds the method by them, and returns before the call when it sets the volume.
        optionalHook(PATCH_NAME, "fades") {
            AudioSinkVolumeFingerprint.let { fingerprint ->
                fingerprint.method.apply {
                    val index = instructions.indexOfFirst(::isTrackVolumeCall)
                    if (index < 0) throw PatchException("Couldn't find where the track's volume is set")
                    val track = when (val call = instructions[index]) {
                        is FiveRegisterInstruction -> call.registerC
                        is RegisterRangeInstruction -> call.startRegister
                        else -> throw PatchException("Unexpected call for the track's volume")
                    }
                    val thisRegister = implementation!!.registerCount - 1
                    // The hook below uses v0, which must not be `this` itself.
                    if (thisRegister < 1) throw PatchException("No free register for the track")

                    // `iget-object output, this, ...` then `iget-object track, output, ...`.
                    fun fieldRead(before: Int, register: Int) = (before - 1 downTo 0).firstOrNull { i ->
                        instructions[i].opcode == Opcode.IGET_OBJECT &&
                            (instructions[i] as TwoRegisterInstruction).registerA == register
                    }
                    val trackRead = fieldRead(index, track)
                        ?: throw PatchException("Couldn't find where the volume's track is read")
                    val trackField = getInstruction<ReferenceInstruction>(trackRead).reference as FieldReference
                    val outputRead = fieldRead(trackRead, getInstruction<TwoRegisterInstruction>(trackRead).registerB)
                        ?: throw PatchException("Couldn't find where the track's output is read")
                    val outputField = getInstruction<ReferenceInstruction>(outputRead).reference as FieldReference
                    if (trackField.type != "Landroid/media/AudioTrack;" ||
                        getInstruction<TwoRegisterInstruction>(outputRead).registerB != thisRegister ||
                        outputField.definingClass != fingerprint.classDef.type
                    ) {
                        throw PatchException("Unexpected reads before the track's volume")
                    }

                    val trackGetter = fingerprint.classDef.addMethod(
                        name = "southstar21_fadeTrack",
                        returnType = "Landroid/media/AudioTrack;",
                        smali = """
                            iget-object v0, p0, $outputField
                            instance-of v1, v0, ${trackField.definingClass}
                            if-eqz v1, :none
                            check-cast v0, ${trackField.definingClass}
                            iget-object v0, v0, $trackField
                            return-object v0
                            :none
                            const/4 v0, 0x0
                            return-object v0
                        """,
                    )
                    // Nothing is in a register yet at the start: v0 is free.
                    addInstructions(
                        0,
                        """
                            invoke-virtual/range { p0 .. p0 }, $trackGetter
                            move-result-object v0
                            invoke-static { v0 }, $FADE_CLASS->track(Landroid/media/AudioTrack;)V
                        """,
                    )
                }
            }
        }

        markExtensionIncluded(EXTENSION_CLASS)
    }
}

/**
 * The seek bar's thickness in 9.35.54, where the time bar builds its own animator, for the style it
 * has (see StyledTimeBarHeightsFingerprint). The extension leaves the plain style's heights alone,
 * as they're its round handle's.
 */
context(patchContext: BytecodePatchContext)
private fun hookStyledSeekBar() {
    val setUp = StyledTimeBarHeightsFingerprint.method
    val index = setUp.instructions.indexOfFirst(::isStyledTimeBarHeightsInit)
    val init = setUp.getInstruction<Instruction35c>(index)
    val animator = init.registerC
    val bar = init.registerD
    val resting = init.registerE
    val dragging = init.registerF
    val duration = init.registerG
    // Whether the bar grows: the one switch the setup picks its heights by.
    val grows = setUp.instructions.take(index).filter { it.opcode == Opcode.IGET_BOOLEAN }
        .map { (it as ReferenceInstruction).reference.toString() }.distinct().singleOrNull()
        ?: throw PatchException("Couldn't find the seek bar's style")
    val field = setUp.instructions.getOrNull(index + 1)?.takeIf {
        it.opcode == Opcode.IPUT_OBJECT && (it as TwoRegisterInstruction).registerA == animator && it.registerB == bar
    }?.let { (it as ReferenceInstruction).reference as FieldReference }
        ?: throw PatchException("Couldn't find the seek bar's height animator")
    val initReference = init.reference as MethodReference
    val growsBridge = extensionMethod(EXTENSION_CLASS, "seekBarGrows", "Z", listOf("Landroid/view/View;")).method
    // Its last parameter is only there for its register.
    val setUpBridge = extensionMethod(
        EXTENSION_CLASS,
        "seekBarSetUp",
        "V",
        listOf("Landroid/view/View;", "I", "I", "I", "Ljava/lang/Object;"),
    ).method

    setUp.addInstructions(
        index,
        """
            invoke-static { v$bar, v$resting }, $EXTENSION_CLASS->seekBarResting(Landroid/view/View;I)I
            move-result v$resting
            invoke-static { v$bar, v$dragging }, $EXTENSION_CLASS->seekBarDragging(Landroid/view/View;I)I
            move-result v$dragging
            invoke-static { v$duration }, $EXTENSION_CLASS->seekBarDuration(I)V
        """,
    )
    growsBridge.addInstructions(
        0,
        """
            check-cast p0, $TIME_BAR
            iget-boolean p0, p0, $grows
            return p0
        """,
    )
    // The bar keeps its animator to itself, and the extension is another class.
    patchContext.mutableClassDefBy(TIME_BAR).fields.first { it.name == field.name && it.type == field.type }.apply {
        setAccessFlags(accessFlags and AccessFlags.PRIVATE.value.inv() or AccessFlags.PUBLIC.value)
    }
    // Only the animator is new: the setup itself would add the bar's touch listeners once more.
    setUpBridge.addInstructions(
        0,
        """
            check-cast p0, $TIME_BAR
            new-instance p4, ${initReference.definingClass}
            invoke-direct { p4, p0, p1, p2, p3 }, $initReference
            iput-object p4, p0, $field
            return-void
        """,
    )
}
