package info.proteo.cupcakelims.tutorial.data

import android.content.Context
import android.content.pm.PackageManager
import android.icu.text.ListFormatter
import android.os.Build
import android.speech.SpeechRecognizer
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.bench.data.OcrTextBackend
import info.proteo.cupcakelims.transcription.data.Translator
import info.proteo.cupcakelims.transcription.data.WhisperModelStore
import info.proteo.cupcakelims.wear.WatchSync
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class TutorialTargetDefinition(
    val platform: String,
    val description: String,
    val capabilities: Map<String, Boolean>
)

data class TutorialTargetsContract(
    val version: Int,
    val platforms: List<String>,
    val targets: Map<String, TutorialTargetDefinition>
) {
    companion object {
        val builtInAndroid = TutorialTargetsContract(
            version = 2,
            platforms = listOf("apple", "android", "windows"),
            targets = mapOf(
                "android-play" to TutorialTargetDefinition(
                    platform = "android",
                    description = "Cupcake LIMS for Android (Google Play flavor).",
                    capabilities = mapOf(
                        "transcription.appleSpeech" to false,
                        "transcription.whisperKit" to false,
                        "transcription.whisperCpp" to true,
                        "transcription.androidOnDevice" to true,
                        "transcription.npu" to false,
                        "translation.onDevice" to true,
                        "scanner.camera" to true,
                        "watch" to true,
                        "bench.wakeWord" to true,
                        "bench.ocr" to true,
                        "feature.protocols" to true,
                        "feature.inventory" to true,
                        "feature.jobs" to true,
                        "feature.benchMode" to true,
                        "feature.backup" to true,
                        "feature.transcription" to true
                    )
                ),
                "android-foss" to TutorialTargetDefinition(
                    platform = "android",
                    description = "Cupcake LIMS for Android (FOSS / F-Droid flavor, no Google services).",
                    capabilities = mapOf(
                        "transcription.appleSpeech" to false,
                        "transcription.whisperKit" to false,
                        "transcription.whisperCpp" to true,
                        "transcription.androidOnDevice" to true,
                        "transcription.npu" to false,
                        "translation.onDevice" to false,
                        "scanner.camera" to true,
                        "watch" to false,
                        "bench.wakeWord" to false,
                        "bench.ocr" to true,
                        "feature.protocols" to true,
                        "feature.inventory" to true,
                        "feature.jobs" to true,
                        "feature.benchMode" to true,
                        "feature.backup" to true,
                        "feature.transcription" to true
                    )
                )
            )
        )

        fun decode(jsonText: String): TutorialTargetsContract {
            val root = Json.parseToJsonElement(jsonText).jsonObject
            val version = root.getValue("version").jsonPrimitive.int
            val platforms = root.getValue("platforms").jsonArray.map { it.jsonPrimitive.content }
            val targets = root.getValue("targets").jsonObject.mapValues { (_, element) ->
                val obj = element.jsonObject
                TutorialTargetDefinition(
                    platform = obj.getValue("platform").jsonPrimitive.content,
                    description = obj.getValue("description").jsonPrimitive.content,
                    capabilities = obj.getValue("capabilities").jsonObject.mapValues { (_, v) ->
                        v.jsonPrimitive.boolean
                    }
                )
            }
            return TutorialTargetsContract(version = version, platforms = platforms, targets = targets)
        }
    }
}

sealed class TutorialTokenValue {
    data class StringValue(val value: String) : TutorialTokenValue()
    data class ListValue(val items: List<String>) : TutorialTokenValue()
}

data class TutorialRuntimeSnapshot(
    val targetId: String,
    val runtimeCapabilities: Map<String, Boolean>,
    val tokenValues: Map<String, TutorialTokenValue>,
    val tokenFallbacks: Map<String, String>,
    val translatorAvailable: Boolean = false
)

fun interface TutorialRuntimeSnapshotProvider {
    fun capture(tokenFallbacks: Map<String, String>): TutorialRuntimeSnapshot
}

@Singleton
class AndroidTutorialCapabilityProvider @Inject constructor(
    @ApplicationContext private val context: Context,
    private val whisperModelStore: WhisperModelStore,
    private val translator: Translator,
    private val ocrTextBackend: OcrTextBackend,
    private val watchSync: WatchSync
) : TutorialRuntimeSnapshotProvider {
    override fun capture(tokenFallbacks: Map<String, String>): TutorialRuntimeSnapshot {
        val whisperDownloaded = whisperModelStore.downloadedVariants().isNotEmpty()
        val speechRecognizerAvailable = isOnDeviceSpeechRecognizerAvailable(context)
        val hasCamera = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
        return buildSnapshot(
            targetId = TutorialCatalog.currentTargetId,
            tokenFallbacks = tokenFallbacks,
            whisperModelDownloaded = whisperDownloaded,
            speechRecognizerAvailable = speechRecognizerAvailable,
            translatorAvailable = translator.isAvailable,
            cameraAvailable = hasCamera,
            ocrModelDownloaded = ocrTextBackend.isAvailable,
            watchPaired = watchSync.isAvailable
        )
    }

    companion object {
        fun isOnDeviceSpeechRecognizerAvailable(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
            return runCatching {
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            }.getOrDefault(false)
        }

        fun buildSnapshot(
            targetId: String = TutorialCatalog.currentTargetId,
            tokenFallbacks: Map<String, String> = emptyMap(),
            whisperModelDownloaded: Boolean,
            speechRecognizerAvailable: Boolean,
            translatorAvailable: Boolean,
            cameraAvailable: Boolean,
            ocrModelDownloaded: Boolean,
            watchPaired: Boolean
        ): TutorialRuntimeSnapshot {
            val runtimeCapabilities = mapOf(
                "device.camera" to cameraAvailable,
                "device.npu" to false,
                "device.speechRecognizer" to speechRecognizerAvailable,
                "device.whisperModelDownloaded" to whisperModelDownloaded,
                "device.ocrModelDownloaded" to ocrModelDownloaded,
                "device.watchPaired" to (targetId == "android-play" && watchPaired)
            )

            val engines = mutableListOf<String>()
            if (whisperModelDownloaded) {
                engines.add("Whisper")
            }
            if (speechRecognizerAvailable) {
                engines.add("Android Speech")
            }

            val tokenValues = mutableMapOf<String, TutorialTokenValue>()
            if (engines.isNotEmpty()) {
                tokenValues["transcription.engines"] = TutorialTokenValue.ListValue(engines)
            }

            return TutorialRuntimeSnapshot(
                targetId = targetId,
                runtimeCapabilities = runtimeCapabilities,
                tokenValues = tokenValues,
                tokenFallbacks = tokenFallbacks,
                translatorAvailable = translatorAvailable
            )
        }
    }
}

object TutorialResolver {
    fun evaluate(
        condition: TutorialCondition,
        targetId: String,
        runtimeCapabilities: Map<String, Boolean>,
        contract: TutorialTargetsContract = TutorialTargetsContract.builtInAndroid
    ): Boolean {
        val target = contract.targets[targetId]
        return when (condition) {
            is TutorialCondition.Leaf -> {
                val value = condition.value
                when {
                    value.startsWith("target:") -> value.removePrefix("target:") == targetId
                    value.startsWith("platform:") -> target?.platform == value.removePrefix("platform:")
                    target != null && target.capabilities.containsKey(value) -> target.capabilities.getValue(value)
                    else -> runtimeCapabilities[value] ?: false
                }
            }
            is TutorialCondition.Not -> !evaluate(condition.inner, targetId, runtimeCapabilities, contract)
            is TutorialCondition.All -> condition.children.all {
                evaluate(it, targetId, runtimeCapabilities, contract)
            }
            is TutorialCondition.AnyOf -> condition.children.any {
                evaluate(it, targetId, runtimeCapabilities, contract)
            }
        }
    }

    fun resolve(
        tutorial: TutorialDefinition,
        targetId: String,
        runtimeCapabilities: Map<String, Boolean>,
        contract: TutorialTargetsContract = TutorialTargetsContract.builtInAndroid
    ): TutorialDefinition? {
        if (tutorial.requires != null &&
            !evaluate(tutorial.requires, targetId, runtimeCapabilities, contract)
        ) {
            return null
        }
        val platform = contract.targets[targetId]?.platform ?: "android"
        val resolvedSteps = mutableListOf<TutorialStep>()
        for (step in tutorial.steps) {
            if (step.whenCondition != null &&
                !evaluate(step.whenCondition, targetId, runtimeCapabilities, contract)
            ) {
                continue
            }
            var title = step.title
            var body = step.bodyOverrides[platform] ?: step.body
            var anchor = step.anchorOverrides[platform] ?: step.anchor
            var fallbackAnchor = step.fallbackAnchor
            var completion = step.completion

            for (variant in step.variants) {
                if (evaluate(variant.whenCondition, targetId, runtimeCapabilities, contract)) {
                    if (variant.title != null) title = variant.title
                    if (variant.body != null) body = variant.body
                    when (val a = variant.anchor) {
                        TutorialOptionalOverride.Absent -> Unit
                        TutorialOptionalOverride.Clear -> anchor = null
                        is TutorialOptionalOverride.Set -> anchor = a.value
                    }
                    when (val f = variant.fallbackAnchor) {
                        TutorialOptionalOverride.Absent -> Unit
                        TutorialOptionalOverride.Clear -> fallbackAnchor = null
                        is TutorialOptionalOverride.Set -> fallbackAnchor = f.value
                    }
                    if (variant.completion != null) completion = variant.completion
                    break
                }
            }

            resolvedSteps.add(
                TutorialStep(
                    id = step.id,
                    title = title,
                    body = body,
                    anchor = anchor,
                    anchorOverrides = emptyMap(),
                    bodyOverrides = emptyMap(),
                    completion = completion,
                    fallbackAnchor = fallbackAnchor,
                    whenCondition = null,
                    variants = emptyList()
                )
            )
        }
        if (resolvedSteps.isEmpty()) return null
        return TutorialDefinition(
            id = tutorial.id,
            version = tutorial.version,
            title = tutorial.title,
            summary = tutorial.summary,
            estimatedMinutes = tutorial.estimatedMinutes,
            steps = resolvedSteps,
            topic = tutorial.topic,
            language = tutorial.language,
            requires = null
        )
    }

    fun renderTokens(
        text: String,
        values: Map<String, TutorialTokenValue>,
        fallbacks: Map<String, String>,
        language: String = "en"
    ): String {
        if (!text.contains("{{")) return text
        val builder = StringBuilder(text.length)
        var cursor = 0
        while (cursor < text.length) {
            val open = text.indexOf("{{", cursor)
            if (open < 0) {
                builder.append(text, cursor, text.length)
                break
            }
            val close = text.indexOf("}}", open + 2)
            if (close < 0) {
                builder.append(text, cursor, text.length)
                break
            }
            builder.append(text, cursor, open)
            val name = text.substring(open + 2, close)
            val replacement = resolveTokenValue(name, values, fallbacks, language)
            if (replacement != null) {
                builder.append(replacement)
            } else {
                builder.append(text, open, close + 2)
            }
            cursor = close + 2
        }
        return builder.toString()
    }

    private fun resolveTokenValue(
        name: String,
        values: Map<String, TutorialTokenValue>,
        fallbacks: Map<String, String>,
        language: String
    ): String? {
        when (val value = values[name]) {
            is TutorialTokenValue.StringValue -> {
                if (value.value.trim().isNotEmpty()) return value.value
            }
            is TutorialTokenValue.ListValue -> {
                val cleaned = value.items.map { it.trim() }.filter { it.isNotEmpty() }
                if (cleaned.isNotEmpty()) {
                    return formatList(cleaned, language)
                }
            }
            null -> Unit
        }
        return fallbacks[name]
    }

    fun formatList(items: List<String>, language: String): String {
        if (items.size == 1) return items[0]
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val formatted = runCatching {
                ListFormatter.getInstance(Locale.forLanguageTag(language)).format(items)
            }.getOrNull()
            if (!formatted.isNullOrEmpty()) return formatted
        }
        val lang = Locale.forLanguageTag(language).language.lowercase(Locale.ROOT)
        return when (lang) {
            "ja", "zh" -> items.joinToString("、")
            "fr" -> if (items.size == 2) {
                "${items[0]} et ${items[1]}"
            } else {
                "${items.dropLast(1).joinToString(", ")} et ${items.last()}"
            }
            "de" -> if (items.size == 2) {
                "${items[0]} und ${items[1]}"
            } else {
                "${items.dropLast(1).joinToString(", ")} und ${items.last()}"
            }
            "es" -> if (items.size == 2) {
                "${items[0]} y ${items[1]}"
            } else {
                "${items.dropLast(1).joinToString(", ")} y ${items.last()}"
            }
            else -> if (items.size == 2) {
                "${items[0]} and ${items[1]}"
            } else {
                "${items.dropLast(1).joinToString(", ")}, and ${items.last()}"
            }
        }
    }

    fun applyTokens(
        tutorial: TutorialDefinition,
        snapshot: TutorialRuntimeSnapshot
    ): TutorialDefinition {
        val render: (String) -> String = { text ->
            renderTokens(
                text = text,
                values = snapshot.tokenValues,
                fallbacks = snapshot.tokenFallbacks,
                language = tutorial.language
            )
        }
        return tutorial.copy(
            title = render(tutorial.title),
            summary = render(tutorial.summary),
            steps = tutorial.steps.map { step ->
                step.copy(
                    title = render(step.title),
                    body = render(step.body)
                )
            }
        )
    }
}
