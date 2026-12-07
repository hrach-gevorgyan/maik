package com.maik.app

import com.maik.app.data.*
import com.maik.app.engine.*
import com.maik.app.ui.chat.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * These rules exist because breaking each of them shipped a broken release.
 *
 * Earlier versions listed models the runtime could not load, GPU-only builds that
 * failed on the CPU fallback, and a 3.7 GB model that locked the phone up.
 */
class ModelCatalogTest {

    @Test
    fun `every bundle is a LiteRT-LM file`() {
        Models.ALL.forEach { model ->
            assertTrue(
                "${model.label} must be a .litertlm bundle: ${model.url}",
                model.url.endsWith(".litertlm")
            )
        }
    }

    @Test
    fun `no GPU-only bundles, since they cannot fall back to CPU`() {
        // A -gpu bundle fails on the CPU backend, which is exactly where the app lands
        // whenever the GPU is refused — and CPU is the default.
        Models.ALL.forEach { model ->
            assertTrue(
                "${model.label} must not be a GPU-only build: ${model.url}",
                !model.url.contains("-gpu.") && !model.url.contains("_gpu.")
            )
        }
    }

    @Test
    fun `no web or chip-specific bundles`() {
        // Web builds target browsers; chip-specific builds only load on that one SoC.
        Models.ALL.forEach { model ->
            val name = model.url.substringAfterLast('/').lowercase()
            assertTrue("${model.label} is a web build", "web" !in name)
            assertTrue(
                "${model.label} is tied to one chip",
                listOf("qualcomm", "tensor", "intel", "mediatek").none { it in name }
            )
        }
    }

    @Test
    fun `every source is an ungated litert-community repo over https`() {
        Models.ALL.forEach { model ->
            assertTrue(model.url, model.url.startsWith("https://huggingface.co/litert-community/"))
        }
    }

    @Test
    fun `ids are unique and filenames keep the bundle extension`() {
        assertEquals(Models.ALL.size, Models.ALL.map { it.id }.toSet().size)
        Models.ALL.forEach { assertTrue(it.fileName, it.fileName.endsWith(".litertlm")) }
    }

    @Test
    fun `declared sizes are plausible, never zero or a placeholder`() {
        Models.ALL.forEach { model ->
            assertTrue("${model.label} has an implausible size", model.approxBytes > 50_000_000L)
        }
    }

    @Test
    fun `an unknown or missing id falls back to the default`() {
        assertEquals(Models.DEFAULT, Models.byId(null))
        assertEquals(Models.GEMMA_4_E4B, Models.byId(Models.GEMMA_4_E4B.id))
        // Chats pinned to models that were removed must still open.
        listOf(
            "deepseek-r1-distill-1.5b-q8",
            "qwen2.5-1.5b-instruct-q8",
            "qwen3.5-2b-int8",
            "phi-4-mini-q8",
            "tinyllama-1.1b-q8"
        ).forEach { assertEquals(it, Models.DEFAULT, Models.byId(it)) }
    }

    @Test
    fun `nothing is offered that a phone cannot actually run`() {
        // Phi-4-mini at 3.7 GB throttled the device, took over a minute per answer
        // and then locked up. Size is not a feature if the result is unusable.
        Models.ALL.forEach { model ->
            assertTrue(
                "${model.label} is too big to be a sensible suggestion",
                model.approxBytes <= Models.MAX_SENSIBLE_BYTES
            )
        }
    }

    @Test
    fun `there is more than one model, so a bad one is not a dead end`() {
        assertTrue(Models.ALL.size >= 2)
    }

    @Test
    fun `the default is one of the offered models`() {
        assertTrue(Models.DEFAULT in Models.ALL)
    }

    @Test
    fun `every download is pinned to a commit and has a checksum`() {
        Models.ALL.forEach { spec ->
            assertFalse("${spec.id} follows a moving branch", spec.url.contains("/resolve/main/"))
            assertTrue("${spec.id} is not pinned", Regex("/resolve/[0-9a-f]{40}/").containsMatchIn(spec.url))
            assertTrue("${spec.id} has no sha256", Regex("^[0-9a-f]{64}$").matches(spec.sha256))
        }
    }

    /**
     * Google's numbers, except the temperature: theirs is 1.0, lowered on purpose for
     * steadier facts (see Sampling.GEMMA). Change them only with a reason.
     */
    @Test
    fun `gemma models sample as Google recommends, but cooler`() {
        Models.ALL.filter { it.id.startsWith("gemma-") }.forEach { spec ->
            assertEquals("${spec.id} temperature", 0.6, spec.sampling.temperature, 0.0)
            assertEquals("${spec.id} top-k", 64, spec.sampling.topK)
            assertEquals("${spec.id} top-p", 0.95, spec.sampling.topP, 0.0)
        }
    }

    @Test
    fun `every sampler is something the runtime can use`() {
        Models.ALL.forEach { spec ->
            assertTrue("${spec.id} temperature", spec.sampling.temperature in 0.0..2.0)
            assertTrue("${spec.id} top-k", spec.sampling.topK >= 1)
            assertTrue("${spec.id} top-p", spec.sampling.topP > 0.0 && spec.sampling.topP <= 1.0)
        }
    }

    /* ---------- the setup screen's first pick ---------- */

    private val gb = 1024L * 1024 * 1024

    @Test
    fun `an unknown memory total counts as enough`() {
        Models.ALL.forEach { assertTrue(Models.fits(it, 0)) }
    }

    @Test
    fun `a model fits from its own minimum up`() {
        val e4b = Models.GEMMA_4_E4B
        assertFalse(Models.fits(e4b, e4b.minRamBytes - 1))
        assertTrue(Models.fits(e4b, e4b.minRamBytes))
    }

    @Test
    fun `setup starts on the model it was opened for when it fits`() {
        assertEquals(Models.GEMMA_4_E2B, Models.firstChoice(Models.GEMMA_4_E2B, 12 * gb))
        assertEquals(Models.GEMMA_4_E4B, Models.firstChoice(Models.GEMMA_4_E4B, 12 * gb))
    }

    @Test
    fun `setup falls back to one that fits rather than one that will not`() {
        assertEquals(Models.GEMMA_4_E2B, Models.firstChoice(Models.GEMMA_4_E4B, 7 * gb))
    }

    @Test
    fun `setup picks nothing when no model fits`() {
        assertEquals(null, Models.firstChoice(Models.GEMMA_4_E4B, 2 * gb))
    }

    /* ---------- when Continue is offered ---------- */

    @Test
    fun `a reply that reached the cap, or nearly, was cut off`() {
        assertTrue(ChatViewModel.hitReplyCap(768, 768))
        assertTrue(ChatViewModel.hitReplyCap(765, 768))
        assertTrue(ChatViewModel.hitReplyCap(800, 768))
    }

    @Test
    fun `a reply that ended well short of the cap was not`() {
        assertFalse(ChatViewModel.hitReplyCap(700, 768))
        assertFalse(ChatViewModel.hitReplyCap(0, 768))
    }
}
