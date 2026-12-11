#!/usr/bin/env python3
"""Source-level checks for the staged official Dictation / Voice Live port."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"

for directory, required in {
    JAVA / "org/telegram/ui/Dictation": {
        "Dictation.java", "DictationAsr.java", "DictationAudio.java",
        "DictationController.java", "DictationModels.java", "DictationRecognizer.java",
        "DictationTranscript.java", "LiveCaptions.java", "SpeechSettingsActivity.java",
    },
    JAVA / "org/telegram/ui/VoiceLive": {
        "VoiceLive.java", "VoiceLiveController.java", "VoiceLiveOverlay.java",
        "VoiceFieldOverlay.java", "VoiceLiveResampler.java",
    },
    JAVA / "org/telegram/ui/Components/voice": {
        "NewVoice.java", "VoiceRimWaves.java", "VoiceTextPanel.java", "VoiceTranscriber.java",
    },
}.items():
    for name in required:
        assert (directory / name).is_file(), f"missing official source: {directory / name}"

media = (JAVA / "org/telegram/messenger/MediaController.java").read_text()
tap = (JAVA / "org/telegram/messenger/VoiceLiveTap.java").read_text()
assert "VoiceLiveTap.feed(buffer, len, sampleRate, VoiceLiveTap.SOURCE_LEGACY)" in media
assert "public static void feed(ByteBuffer buf, int len, int sampleRate, int source)" in tap
assert "public static void setSink(Sink s)" in tap
assert "public static void clearSink(Sink s)" in tap

strings = (ROOT / "TMessagesProj/src/main/res/values/strings.xml").read_text()
source_text = "\n".join(
    p.read_text(errors="ignore")
    for base in ("Dictation", "VoiceLive", "Components/voice")
    for p in (JAVA / "org/telegram/ui" / base).glob("*.java")
)
for name in sorted(set(re.findall(r"R\.string\.([A-Za-z0-9_]+)", source_text))):
    assert f'name="{name}"' in strings, f"missing string resource: {name}"

for name in ("speech_privacy_cube", "speech_privacy_download", "speech_privacy_lock", "speech_row_captions", "speech_row_lock", "speech_row_mic", "voice_field_send_text"):
    assert (ROOT / "TMessagesProj/src/main/res/drawable" / f"{name}.xml").is_file(), name
for name in ("chat_audio_record_delete_outline", "ic_delete", "star_premium_2"):
    assert (ROOT / "TMessagesProj/src/main/res/raw" / f"{name}.json").is_file(), name

ET.parse(ROOT / "TMessagesProj/src/main/res/values/strings.xml")
print("Voice Live / Dictation integration source checks: PASS")
