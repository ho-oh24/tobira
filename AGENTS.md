# Project instructions (tobira)

`tobira` は Android System WebView ベースのブラウザ（Kotlin / Gradle / Android View）。

手元に `personal/` ディレクトリがある環境では、`personal/AGENTS.md` のルールも併せて読み、私用版の運用・配布手順はそちらに従うこと。

## 基本ルール

- 言語は日本語（コード・識別子・コマンドを除く）。
- ユーザーに Issue へ言及するときは `#12` だけで書かず、`#12 タイトル` の形で書く。

## 構成と拡張口

- `app/` は単体でビルドできる公開版（`oss` フレーバー）本体。Compose は使わず Android View（XML / ViewBinding）で組む。
- 個人向けの追加機能や署名設定は `personal/` があるときだけ有効になる `personal` フレーバーに分離している。`app/` のコード・manifest・リソースには個人環境固有の参照を書かず、`extension/BrowserExtension.kt` の差し込み口を通す。

## 作業と検証

1. **ブランチ**: `master` で直接作業せず、`origin/master` から worktree と専用ブランチを切って作業する。
2. **検証**:
   - `personal/` が無い環境: `gradlew :app:compileOssDebugKotlin :app:testOssDebugUnitTest`（manifest 変更時は `:app:processOssDebugMainManifest` も実行）。
   - `personal/` がある環境: `gradlew :app:compileOssDebugKotlin :app:compilePersonalDebugKotlin :app:testOssDebugUnitTest :app:testPersonalDebugUnitTest`（manifest 変更時は `:app:processOssDebugMainManifest :app:processPersonalDebugMainManifest` も実行）。
   - 実機での動作は未確認であれば「未確認」と明記する。
3. **Git**:
   - コミットメッセージは 1 行で変更内容が分かるように書く（既存の `feat:` / `fix:` / `refactor:` 形式に合わせる）。
   - コミット前に `git status` と `git diff --check` を確認し、ビルド生成物・`local.properties`・鍵ファイルを含めない。
