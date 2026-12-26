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
        # The glob is resolved per build target so a single-ABI build can be
        # published without pretending to be the universal package.
        self.assertEqual(
            inputs['path'], 'TMessagesProj/build/outputs/apk/staging/${{ env.APK_GLOB }}'
        )
        # Unarchived uploads use the real .apk filename, not a misleading label.
        self.assertNotIn('name', inputs)
        self.assertNotIn('compression-level', inputs)

    def test_uploaded_digest_is_checked_against_the_signed_apk(self):
        upload_index = next(i for i, step in enumerate(self.steps) if step.get('id') == 'upload_apk')
        digest_step = self.steps[upload_index + 1]
        self.assertEqual(digest_step['name'], 'Verify uploaded artifact digest matches signed APK')
        self.assertIn('steps.upload_apk.outputs.artifact-digest', digest_step['env']['ARTIFACT_DIGEST'])
        script = digest_step['run']
        self.assertIn('sha256sum "$apk"', script)
        self.assertIn('if [ "$ARTIFACT_DIGEST" != "$sha256" ]', script)

    def test_download_uses_the_unarchived_artifact_capable_action(self):
        # /artifacts/{id}/zip answers 404 for archive:false uploads, so the
        # workflow must use download-artifact@v8, which understands them.
        downloads = [step for step in self.steps if step.get('id') == 'download_apk']
        self.assertEqual(len(downloads), 1)
        download = downloads[0]
        self.assertEqual(download['uses'], 'actions/download-artifact@v8')
        self.assertEqual(
            download['with']['artifact-ids'], '${{ steps.upload_apk.outputs.artifact-id }}'
        )
        self.assertIs(download.get('continue-on-error'), True)

    def test_download_is_compared_with_the_signed_original(self):
        upload_index = next(i for i, step in enumerate(self.steps) if step.get('id') == 'upload_apk')
        verify = self.steps[upload_index + 3]
        self.assertEqual(verify['name'], 'Verify downloaded APK matches signed original')
        self.assertIn('steps.upload_apk.outputs.artifact-url', verify['env']['ARTIFACT_URL'])
        script = verify['run']
        self.assertIn('cmp -s "$apk" "$downloaded_apk"', script)
        self.assertIn('apksigner" verify --verbose "$downloaded_apk"', script)
        self.assertIn('sha256sum "$apk"', script)
        self.assertIn('GITHUB_STEP_SUMMARY', script)
        self.assertIn('无需解压', script)
        # Never publish when neither the digest nor the download could vouch for the APK.
        self.assertIn('ARTIFACT_DIGEST_VERIFIED', script)

    def test_single_universal_apk_and_signature_checks_remain(self):
        scripts = '\n'.join(step.get('run', '') for step in self.steps)
        self.assertIn('"${#apks[@]}" -ne 1', scripts)
        self.assertIn('--v1-signing-enabled true', scripts)
        self.assertIn('--v2-signing-enabled true', scripts)
        # 通用包仍要求四个 ABI 齐全，但列表由目标解析步骤给出。
        self.assertIn('for abi in $EXPECTED_ABIS', scripts)
        self.assertIn("abis='armeabi-v7a arm64-v8a x86 x86_64'", scripts)
        self.assertIn('unzip -t "$apk"', scripts)
        self.assertIn('52013a967b6f40d49ea4afa88d14e3149d14455d56d6eceebd3a4e89f26314c7', scripts)


    def test_build_target_is_resolved_before_gradle_runs(self):
        names = [step.get('name') for step in self.steps]
        self.assertIn('Resolve build target', names)
        resolve = next(step for step in self.steps if step.get('name') == 'Resolve build target')
        script = resolve['run']
        self.assertIn("NATIVE_TARGET=$target", script)
        self.assertIn("APK_GLOB=$glob", script)
        self.assertIn("EXPECTED_ABIS=$abis", script)
        self.assertIn('arm64-v8a', script)
        build_index = names.index('Build with Gradle')
        self.assertLess(names.index('Resolve build target'), build_index)
        build = self.steps[build_index]
        self.assertNotIn('env', build)
        self.assertEqual(build['run'], './gradlew :TMessagesProj:assembleStaging -x :TMessagesProj:uploadCrashlyticsMappingFileStaging --no-daemon --parallel --build-cache')


if __name__ == '__main__':
    unittest.main(verbosity=2)
