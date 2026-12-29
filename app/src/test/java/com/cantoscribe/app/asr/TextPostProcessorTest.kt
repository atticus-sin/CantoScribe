package com.cantoscribe.app.asr

import com.cantoscribe.app.model.ScriptMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextPostProcessorTest {

    @Test
    fun stripsSenseVoiceMetadataTags() {
        val raw = "<|yue|><|NEUTRAL|><|Speech|><|woitn|>今日天气好好"
        assertEquals("今日天气好好", TextPostProcessor.stripModelTags(raw))
    }

    @Test
    fun convertsHkCantoneseAndPreservesEmbeddedEnglish() {
        val raw = "<|yue|><|NEUTRAL|><|Speech|>个user feedback话个flow唔make sense，不如我哋听日sync一sync先。"
        val result = TextPostProcessor.formatTranscript(
            rawText = raw,
            scriptMode = ScriptMode.HK_TRADITIONAL,
        )
        assertTrue("Expected HK traditional 話: $result", result.contains("話"))
        assertTrue("Expected HK traditional 個: $result", result.contains("個"))
        assertTrue("Expected HK traditional 聽日: $result", result.contains("聽日"))
        assertTrue("Expected colloquial 佢/唔/我哋 preserved: $result", result.contains("唔") && result.contains("我哋"))
        assertTrue("Expected English words untouched: $result", result.contains("user feedback") && result.contains("make sense") && result.contains("sync"))
    }

    @Test
    fun preservesPureEnglishTextUntouched() {
        val raw = "Hey, can we push the Pixel 11 Pro XL release to 3:30 PM?"
        val result = TextPostProcessor.formatTranscript(
            rawText = raw,
            scriptMode = ScriptMode.HK_TRADITIONAL,
        )
        assertEquals(raw, result)
    }

    @Test
    fun appliesPunctuationBeforeOpenCcConversion() {
        val raw = "今日去铜锣湾开会"
        val result = TextPostProcessor.formatTranscript(
            rawText = raw,
            scriptMode = ScriptMode.HK_TRADITIONAL,
            punctuationRestorer = { input -> "$input。" },
        )
        assertEquals("今日去銅鑼灣開會。", result)
    }

    @Test
    fun keepsSimplifiedWhenSelected() {
        val raw = "今日去铜锣湾开会prepare个deck"
        val result = TextPostProcessor.formatTranscript(
            rawText = raw,
            scriptMode = ScriptMode.SIMPLIFIED,
        )
        assertEquals("今日去铜锣湾开会 prepare 个 deck", result)
    }

    @Test
    fun stripsQwen3AsrLanguagePrefix() {
        val raw = "language Cantonese<asr_text>好啊，好啊，而家即刻试下佢先，download 紧啊！"
        assertEquals(
            "好啊，好啊，而家即刻试下佢先，download 紧啊！",
            TextPostProcessor.stripModelTags(raw),
        )
        assertEquals(
            "好啊，好啊，而家即刻試下佢先，download 緊啊！",
            TextPostProcessor.formatTranscript(raw, ScriptMode.HK_TRADITIONAL),
        )
        assertEquals("yue", TextPostProcessor.extractModelLanguage(raw))
    }

    @Test
    fun stripsQwen3AsrVariantsAndPreservesNormalLanguageWord() {
        assertEquals("", TextPostProcessor.stripModelTags("language None<asr_text>"))
        assertEquals("", TextPostProcessor.extractModelLanguage("language None<asr_text>"))
        assertEquals("Hello world", TextPostProcessor.stripModelTags("<|im_start|>language English<asr_text>Hello world<|im_end|>"))
        assertEquals("en", TextPostProcessor.extractModelLanguage("language English<asr_text>Hello world"))
        assertEquals("好啊", TextPostProcessor.stripModelTags("<asr_text>好啊</asr_text>"))
        assertEquals(
            "This language is Cantonese",
            TextPostProcessor.stripModelTags("This language is Cantonese"),
        )
    }
}
