<img src="assets/icon.svg" width="64" height="64" alt="">

# tobira

Android System WebView を使った片手操作向けの Android ブラウザです（Android 10 以降）。

## 主な機能

- タブバーとアドレスバーの配置変更（上下左右・自動収納）、アドレスバーの左右スワイプでのタブ移動
- リンク・画像・アドレスバー・クイックアクセスのパイメニュー操作と項目編集
- 検索エンジンのスワイプ切り替えとショートカット検索
- 広告・トラッカーブロック（ABP 形式のフィルタ購読）と検索結果のサイト除外（uBlacklist 形式）
- リーダー表示、PDF ビューア、画面分割、プライベートタブ、バックグラウンド再生

## ビルド

JDK 17 以降と Android SDK（API 36）が必要です。

```sh
./gradlew :app:assembleOssDebug
```

単体テストは `./gradlew :app:testOssDebugUnitTest` で実行できます。

## サポート方針

個人用途で作っているブラウザを公開しています。バグ報告は歓迎しますが、返信や対応は気が向いたときになります。大きな変更の Pull Request は先に Issue で相談してください。作者の好みに合わない機能追加は断ることがあります。

## ライセンス

[MIT License](LICENSE) で公開しています。同梱しているサードパーティ製コンポーネントのライセンスは [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) を参照してください。
