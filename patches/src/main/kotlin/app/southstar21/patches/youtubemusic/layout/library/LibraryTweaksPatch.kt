package app.southstar21.patches.youtubemusic.layout.library

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.southstar21.patches.youtubemusic.misc.extension.youTubeMusicPatch
import app.southstar21.patches.youtubemusic.misc.extension.youTubeMusicSharedExtensionPatch
import app.southstar21.util.extensionMethod
import app.southstar21.util.markExtensionIncluded
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val EXTENSION_CLASS =
    "Lapp/southstar21/extension/youtubemusic/library/LibraryTweaksPatch;"

/**
 * LocalSearchUtils' check for searching your downloads: a server setting (read by the method it
 * calls first), and being signed in.
 */
internal object LocalSearchEnabledFingerprint : Fingerprint(
    returnType = "Z",
    parameters = listOf(),
    custom = { method, classDef ->
        method.name != "<clinit>" && classDef.methods.any { other ->
            other.name == "<clinit>" && other.implementation?.instructions?.any {
                ((it as? ReferenceInstruction)?.reference)?.toString() ==
                    "com/google/android/apps/youtube/music/search/LocalSearchUtils"
            } == true
        }
    },
)

/**
 * A browse navigation (takes the command, its extras and how it was started), the one the
 * patch reads a command's browse endpoint like. 9.35.54 has only TabNavigationFingerprint's.
 */
internal object BrowseNavigationFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("avatar_menu_activate_switch_account", "FEmusic_playlist_import", "FEmusic_radio_builder"),
    custom = { method, _ ->
        method.parameterTypes.size == 3 && method.parameterTypes[1].toString() == "Ljava/util/Map;"
    },
)

/** The navigation the bottom bar's tabs go through, with the Library's own cases. */
internal object TabNavigationFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("avatar_menu_activate_switch_account", "playlist_edit_mode"),
    custom = { method, _ ->
        method.parameterTypes.size == 3 && method.parameterTypes[1].toString() == "Ljava/util/Map;"
    },
)

@Suppress("unused")
val youTubeMusicLibraryTweaksPatch = youTubeMusicPatch(
    name = "Library tweaks",
    description = "Adds a Downloads tab to search, to find songs, albums and playlists among your downloads, " +
        "offline too, and makes the Library open with the filter you last picked. Both can be switched off " +
        "in the southstar21 Patches menu in the top bar.",
    default = false,
) {
    dependsOn(youTubeMusicSharedExtensionPatch)

    execute {
        // The server setting behind searching downloads. YouTube Music checks it for the search
        // tab and for indexing the downloads, so the extension answers it for both.
        val setting = LocalSearchEnabledFingerprint.method.instructions.firstNotNullOfOrNull {
            ((it as? ReferenceInstruction)?.reference as? MethodReference)
                ?.takeIf { reference -> it.opcode == Opcode.INVOKE_VIRTUAL && reference.returnType == "Z" }
        } ?: throw PatchException("Couldn't find the downloads search setting")
        mutableClassDefBy(setting.definingClass).methods.single {
            it.name == setting.name && it.parameterTypes.isEmpty() && it.returnType == "Z"
        }.apply {
            instructions.withIndex().filter { it.value.opcode == Opcode.RETURN }.map { it.index }
                .reversed().forEach { index ->
                    val register = (instructions[index] as OneRegisterInstruction).registerA
                    addInstructions(
                        index,
                        """
                            invoke-static { v$register }, $EXTENSION_CLASS->searchDownloads(Z)Z
                            move-result v$register
                        """,
                    )
                }
        }

        // A bridge for the extension to read a command's browse id, as YouTube Music does.
        BrowseNavigationFingerprint.methodOrNull?.apply {
            fun fail(what: String): Nothing = throw PatchException("Couldn't find $what")
            val list = instructions.toList()
            val hasIndex = list.indexOfFirst {
                it.opcode == Opcode.INVOKE_STATIC &&
                    ((it as ReferenceInstruction).reference as MethodReference).let { call ->
                        call.parameterTypes.size == 2 && call.returnType == "Z"
                    }
            }
            if (hasIndex < 0) fail("the extension check")
            val has = (list[hasIndex] as ReferenceInstruction).reference as MethodReference
            // The extension it checks for, read just before.
            val extension = list.subList(0, hasIndex).lastOrNull { it.opcode == Opcode.SGET_OBJECT }
                ?.let { (it as ReferenceInstruction).reference as FieldReference } ?: fail("the browse extension")
            val get = list.drop(hasIndex).firstNotNullOfOrNull {
                ((it as? ReferenceInstruction)?.reference as? MethodReference)?.takeIf { call ->
                    it.opcode == Opcode.INVOKE_STATIC && call.definingClass == has.definingClass &&
                        call.returnType == "Ljava/lang/Object;"
                }
            } ?: fail("the extension getter")
            val castIndex = list.indexOfFirst { it.opcode == Opcode.CHECK_CAST }
            if (castIndex < 0) fail("the browse endpoint")
            val endpointType = ((list[castIndex] as ReferenceInstruction).reference as TypeReference).type
            // The endpoint's first field read is its browse id.
            val browseId = list.drop(castIndex).firstNotNullOfOrNull {
                ((it as? ReferenceInstruction)?.reference as? FieldReference)?.takeIf { field ->
                    it.opcode == Opcode.IGET_OBJECT && field.definingClass == endpointType &&
                        field.type == "Ljava/lang/String;"
                }
            } ?: fail("the browse id")
            Fingerprint(
                definingClass = EXTENSION_CLASS,
                name = "browseId",
                returnType = "Ljava/lang/String;",
                parameters = listOf("Ljava/lang/Object;", "Ljava/lang/Object;", "I"),
            ).method.addInstructions(
                0,
                """
                    check-cast p0, ${has.parameterTypes[0]}
                    sget-object p1, $extension
                    invoke-static { p0, p1 }, $has
                    move-result p2
                    if-eqz p2, :none
                    invoke-static { p0, p1 }, $get
                    move-result-object p0
                    check-cast p0, $endpointType
                    iget-object p0, p0, $browseId
                    return-object p0
                    :none
                    const/4 p0, 0x0
                    return-object p0
                """,
            )
        } ?: bridgeInlinedBrowseId()

        // Opening a page from the bottom bar or a link: notes when it's the Library.
        TabNavigationFingerprint.method.addInstructions(
            0,
            "invoke-static/range { p1 .. p1 }, $EXTENSION_CLASS->onNavigate(Ljava/lang/Object;)V",
        )

        markExtensionIncluded(EXTENSION_CLASS)
    }
}

/**
 * The same bridge for 9.35.54, where reading a command's browse endpoint is written out in the
 * navigation itself: the extension's full form, a check that it's one for this kind of message, the
 * value the message's extensions hold for the extension's key (null without one), and what the
 * extension makes of that value.
 */
context(_: BytecodePatchContext)
private fun bridgeInlinedBrowseId() {
    fun fail(what: String): Nothing = throw PatchException("Couldn't find $what")
    val list = TabNavigationFingerprint.method.instructions.toList()
    fun call(at: Int, opcode: Opcode) = list.getOrNull(at)?.takeIf { it.opcode == opcode }
        ?.let { (it as ReferenceInstruction).reference as MethodReference }
    fun field(at: Int, opcode: Opcode) = list.getOrNull(at)?.takeIf { it.opcode == opcode }
        ?.let { (it as ReferenceInstruction).reference as FieldReference }

    // The first value read, with what goes before it.
    val getIndex = list.indices.firstOrNull { i ->
        val get = call(i, Opcode.INVOKE_VIRTUAL)
        val key = field(i - 1, Opcode.IGET_OBJECT)
        val extensions = field(i - 2, Opcode.IGET_OBJECT)
        get != null && key != null && extensions != null && get.returnType == "Ljava/lang/Object;" &&
            get.definingClass == extensions.type && get.parameterTypes.map { it.toString() } == listOf(key.type)
    } ?: fail("where the browse endpoint is read")
    val get = call(getIndex, Opcode.INVOKE_VIRTUAL)!!
    val key = field(getIndex - 1, Opcode.IGET_OBJECT)!!
    val extensions = field(getIndex - 2, Opcode.IGET_OBJECT)!!
    val check = call(getIndex - 3, Opcode.INVOKE_VIRTUAL)?.takeIf {
        it.definingClass == extensions.definingClass && it.returnType == "V" &&
            it.parameterTypes.map { type -> type.toString() } == listOf(key.definingClass)
    } ?: fail("the extension check")
    val full = call(getIndex - 5, Opcode.INVOKE_STATIC)?.takeIf {
        it.returnType == key.definingClass && it.parameterTypes.size == 1
    } ?: fail("the extension's full form")
    val extension = field(getIndex - 6, Opcode.SGET_OBJECT) ?: fail("the browse extension")
    val convert = list.drop(getIndex + 1).firstNotNullOfOrNull {
        ((it as? ReferenceInstruction)?.reference as? MethodReference)?.takeIf { call ->
            it.opcode == Opcode.INVOKE_VIRTUAL && call.definingClass == key.definingClass &&
                call.returnType == "Ljava/lang/Object;" &&
                call.parameterTypes.map { type -> type.toString() } == listOf("Ljava/lang/Object;")
        }
    } ?: fail("the extension's value")
    // What it's cast to is the endpoint, whose first field read is its browse id.
    val castIndex = (getIndex until list.size).firstOrNull { list[it].opcode == Opcode.CHECK_CAST }
        ?: fail("the browse endpoint")
    val endpointType = ((list[castIndex] as ReferenceInstruction).reference as TypeReference).type
    val browseId = field(castIndex + 1, Opcode.IGET_OBJECT)?.takeIf {
        it.definingClass == endpointType && it.type == "Ljava/lang/String;"
    } ?: fail("the browse id")

    extensionMethod(
        EXTENSION_CLASS,
        "browseId",
        "Ljava/lang/String;",
        listOf("Ljava/lang/Object;", "Ljava/lang/Object;", "I"),
    ).method.addInstructions(
        0,
        """
            check-cast p0, ${extensions.definingClass}
            sget-object p1, $extension
            invoke-static { p1 }, $full
            move-result-object p1
            invoke-virtual { p0, p1 }, $check
            iget-object p0, p0, $extensions
            iget-object p2, p1, $key
            invoke-virtual { p0, p2 }, $get
            move-result-object p0
            if-eqz p0, :none
            invoke-virtual { p1, p0 }, $convert
            move-result-object p0
            check-cast p0, $endpointType
            iget-object p0, p0, $browseId
            return-object p0
            :none
            const/4 p0, 0x0
            return-object p0
        """,
    )
}
