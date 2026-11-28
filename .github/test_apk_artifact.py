#!/usr/bin/env python3
"""Guard the Android APK download contract without building the app."""
from pathlib import Path
import unittest

import yaml

WORKFLOW = Path(__file__).parent / 'workflows' / 'build_apk.yml'


class ApkArtifactContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.workflow = yaml.safe_load(WORKFLOW.read_text(encoding='utf-8'))
        cls.steps = cls.workflow['jobs']['build']['steps']

    def test_single_apk_is_uploaded_without_an_outer_zip(self):
        uploads = [step for step in self.steps if step.get('id') == 'upload_apk']
        self.assertEqual(len(uploads), 1)
        upload = uploads[0]
        self.assertEqual(upload['uses'], 'actions/upload-artifact@v7')
        inputs = upload['with']
        self.assertIs(inputs['archive'], False)
        self.assertEqual(inputs['if-no-files-found'], 'error')
        self.assertEqual(inputs['path'], 'TMessagesProj/build/outputs/apk/staging/*-universal.apk')
        # Unarchived uploads use the real .apk filename, not a misleading label.
        self.assertNotIn('name', inputs)
        self.assertNotIn('compression-level', inputs)

    def test_download_is_compared_with_the_signed_original(self):
        upload_index = next(i for i, step in enumerate(self.steps) if step.get('id') == 'upload_apk')
        verify = self.steps[upload_index + 1]
        script = verify['run']
        self.assertIn('steps.upload_apk.outputs.artifact-id', verify['env']['ARTIFACT_ID'])
        self.assertIn('gh api ', script)
        self.assertIn('cmp -s "$apk" "$downloaded_apk"', script)
        self.assertIn('apksigner" verify --verbose "$downloaded_apk"', script)
        self.assertIn('sha256sum "$apk"', script)
        self.assertIn('GITHUB_STEP_SUMMARY', script)
        self.assertIn('无需解压', script)

    def test_single_universal_apk_and_signature_checks_remain(self):
        scripts = '\n'.join(step.get('run', '') for step in self.steps)
        self.assertIn('"${#apks[@]}" -ne 1', scripts)
        self.assertIn('--v1-signing-enabled true', scripts)
        self.assertIn('--v2-signing-enabled true', scripts)
        self.assertIn('for abi in armeabi-v7a arm64-v8a x86 x86_64', scripts)
        self.assertIn('unzip -t "$apk"', scripts)
        self.assertIn('52013a967b6f40d49ea4afa88d14e3149d14455d56d6eceebd3a4e89f26314c7', scripts)


if __name__ == '__main__':
    unittest.main(verbosity=2)
