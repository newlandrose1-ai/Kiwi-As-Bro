/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

const FOUNDATION_FILES = [
  'README.md',
  'android/settings.gradle.kts',
  'android/build.gradle.kts',
  'android/gradle.properties',
  'android/gradle/libs.versions.toml',
  'android/app/build.gradle.kts',
  'android/app/proguard-rules.pro',
  'android/app/src/main/AndroidManifest.xml',
  'android/app/src/main/res/values/strings.xml',
  'android/app/src/main/res/values/colors.xml',
  'android/app/src/main/res/values/themes.xml',
  'android/app/src/main/res/values-night/themes.xml',
  'android/app/src/main/res/drawable/ic_launcher_foreground.xml',
  'android/app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml',
  'android/app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml',
  'server.ts',
  'server/transcribe.ts',
  'android/app/src/main/res/xml/network_security_config.xml',
  'android/app/src/main/res/xml/chur_widget_info.xml',
  'android/app/src/main/res/xml/file_paths.xml',
  'android/app/src/main/assets/nz_glossary.json',
  'android/app/src/main/java/nz/kiwivoicepad/KiwiVoicePadApp.kt',
  'android/app/src/main/java/nz/kiwivoicepad/MainActivity.kt',
  'android/app/src/main/java/nz/kiwivoicepad/widget/ChurWidget.kt',
  'android/app/src/main/java/nz/kiwivoicepad/widget/ChurWidgetReceiver.kt',
  'android/app/src/main/java/nz/kiwivoicepad/audio/AudioModels.kt',
  'android/app/src/main/java/nz/kiwivoicepad/audio/AudioPreprocessor.kt',
  'android/app/src/main/java/nz/kiwivoicepad/audio/PcmAudioRecorder.kt',
  'android/app/src/main/java/nz/kiwivoicepad/audio/DebugAudioPlayer.kt',
  'android/app/src/test/java/nz/kiwivoicepad/audio/AudioPreprocessorTest.kt',
  'android/app/src/main/java/nz/kiwivoicepad/data/FoundationDataModels.kt',
  'android/app/src/main/java/nz/kiwivoicepad/data/LanguagePreferencesStore.kt',
  'android/app/src/main/java/nz/kiwivoicepad/data/local/TranscriptHistoryEntity.kt',
  'android/app/src/main/java/nz/kiwivoicepad/data/local/TranscriptHistoryDao.kt',
  'android/app/src/main/java/nz/kiwivoicepad/data/local/KiwiVoiceDatabase.kt',
  'android/app/src/main/java/nz/kiwivoicepad/domain/model/DictationModels.kt',
  'android/app/src/main/java/nz/kiwivoicepad/domain/model/TranscriptHistoryRecord.kt',
  'android/app/src/main/java/nz/kiwivoicepad/transcription/TranscriptionModels.kt',
  'android/app/src/main/java/nz/kiwivoicepad/transcription/TranscriptionEngine.kt',
  'android/app/src/main/java/nz/kiwivoicepad/transcription/GeminiTranscriptionEngine.kt',
  'android/app/src/main/java/nz/kiwivoicepad/transcription/PendingTranscriptionQueue.kt',
  'android/app/src/main/java/nz/kiwivoicepad/transcription/NetworkConnectivityObserver.kt',
  'android/app/src/main/java/nz/kiwivoicepad/glossary/GlossaryModels.kt',
  'android/app/src/main/java/nz/kiwivoicepad/glossary/BundledGlossaryLoader.kt',
  'android/app/src/main/java/nz/kiwivoicepad/glossary/CorrectionEngine.kt',
  'android/app/src/main/java/nz/kiwivoicepad/evaluation/EvaluationModels.kt',
  'android/app/src/main/java/nz/kiwivoicepad/evaluation/WerCalculator.kt',
  'android/app/src/main/java/nz/kiwivoicepad/evaluation/AccuracyLabStore.kt',
  'android/app/src/main/java/nz/kiwivoicepad/evaluation/AccuracyLabViewModel.kt',
  'android/app/src/main/java/nz/kiwivoicepad/evaluation/AccuracyLabScreen.kt',
  'android/app/src/test/java/nz/kiwivoicepad/evaluation/WerCalculatorTest.kt',
  'android/app/src/main/java/nz/kiwivoicepad/settings/SettingsUiState.kt',
  'android/app/src/main/java/nz/kiwivoicepad/settings/SettingsScreen.kt',
  'android/app/src/main/java/nz/kiwivoicepad/settings/GlossaryManagerScreen.kt',
  'android/app/src/main/java/nz/kiwivoicepad/settings/PersonalDictionaryScreen.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/theme/Color.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/theme/Type.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/theme/Theme.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/components/DictationCard.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/components/AccentProfileChip.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/components/ConfidenceText.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/components/TranscriptField.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/components/MicButton.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/components/ActionRow.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/components/DebugPlaybackBar.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/components/DebugCorrectionLog.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/components/WordCorrectionSheet.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/components/RecentCorrectionsStrip.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/components/PermissionDialogs.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/dictation/DictationUiState.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/dictation/DictationViewModel.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/dictation/DictationPopupScreen.kt',
  'android/app/src/main/java/nz/kiwivoicepad/ui/history/HistoryScreen.kt',
];

export default function App() {
  return (
    <main className="min-h-screen bg-[#F6F3EC] text-[#1C1B18] px-6 py-10 flex items-center justify-center">
      <div className="w-full max-w-2xl rounded-3xl bg-[#FAF8F4] border border-[#D9D3C7] p-8 shadow-sm">
        <div className="flex items-center justify-between gap-4 mb-4">
          <h1 className="text-xl font-semibold tracking-tight">Kiwi Voice Pad</h1>
          <span className="rounded-lg bg-[#E4DEC9] text-[#5D5950] px-2.5 py-1 text-xs font-medium">
            Native Android · Foundation
          </span>
        </div>
        <p className="text-sm text-[#5D5950] leading-relaxed mb-6">
          Native Android project (Kotlin, Jetpack Compose, Material 3, Min SDK 26, Target SDK 35) located in{' '}
          <code className="font-mono text-[#1C1B18]">/android</code>. Foundation packages, reusable Compose components,
          static popup card, Settings shell, and debug-flagged Accuracy Lab shell are ready.
        </p>
        <div className="rounded-2xl bg-[#F3EFE6] p-4">
          <h2 className="text-xs font-semibold uppercase tracking-wider text-[#5D5950] mb-3">
            Android Foundation Files
          </h2>
          <ul className="space-y-1 text-xs font-mono text-[#1C1B18] max-h-72 overflow-y-auto">
            {FOUNDATION_FILES.map((file) => (
              <li key={file}>{file}</li>
            ))}
          </ul>
        </div>
      </div>
    </main>
  );
}
