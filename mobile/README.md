# Anker Monitor (スマホアプリ)

記録している Mac のバックエンド (`anker_monitor.py`) を読んで、
ポータブル電源の残量・入出力・充電状態と、月ごとの電力量をスマホで見るアプリ。Android と iOS (画面のみ。ウィジェットは Android だけ)。

- **いま タブ**: 機器ごとの残量 %、入力 W / 出力 W、充電中かどうか、接続状態 (`GET /status`)。表示中は 3 秒おきに読む。
  - 入力 / 出力はダッシュボードと同じく、緑 / オレンジの「›››」矢印が流れるアニメーションで出す (0 W の側は灰色で止まる)。
  - 一番上に、今日のぶんの節約額・入力・出力 (全機器の合計。数え方も、印の付け方も 月ごと タブと同じ)。今日の記録がまだ無ければ出ない。
  - 入力・出力の下に、ダッシュボードと同じ札 (「AC出力 ON」「TOU ON 20%」「バイパス 480 W」) を並べる。
    バイパス (AC 入力をそのまま AC 出力へ流している状態) の側は、矢印と W を紫にする。
  - 機器どうしで給電しているときは、ダッシュボードと同じくその W も矢印の入力・出力に含め、別の行に **Transfer** の W (相手が受け取った W) と送り側のロス (送った W − 受け取った W) も出す。
    (月ごと タブの入力・出力の合計には Transfer を含めない。)
  - 右上に天気 (いまの天気・気温、今日の最高/最低・日照)。天気の場所を設定していなければ出ない。
    タップすると `GET /api/weather-hourly` を読み、1 時間ごとの天気 (時刻・天気・気温・降水確率) を横に並べる。「いま」のカードを左端にして開く。
- **月ごと タブ**: `GET /api/daily?from=0` を読み (表示中は 1 分おきに読み直す。いま タブの今日のぶんも同じ)、直近 3 か月の電力量を出す。
  今月は節約額・入力・ソーラー・出力・Transfer・バイパス・ロス・日照、先月より前は節約額・ソーラー・出力・日照だけ。
  ダッシュボードと同じく、色を付けるのは項目の印だけで、数値は地の文字色、単位 (kWh・円・h) は灰色の小さい字で出す。
  印は、節約・入力・出力・バイパス・ロスが項目名のラベル、ソーラー・Transfer・日照が絵 (絵の意味は画面の一番下に書く)。
  「さらに前の月を表示」で記録のある一番古い月までさかのぼれる。月をタップすると日ごとの行 (天気と最高/最低つき) を開く。
  節約額と Transfer の数え方はダッシュボード (`dashboard.html` の `dailyAgg()`) と同じで、全機器の合計。
  バイパスのぶんは入力・出力の両方に含め、節約には数えない。バイパスがあった月は、まとめと日ごとの出力の下に出す。
  単価・天気の場所の変更はダッシュボードで行う (スマホのトークンは読み取り専用)。
- **ホーム画面ウィジェット**: 機器ごとに「入力 W ››› 残量 % ››› 出力 W」(緑 / オレンジの矢印が ViewFlipper のコマ送りで流れる) と充電 / 放電。
  高さが足りないときは 1 行に詰め、名前を削って W と残量を残す。
  一番下に、いつの値かを小さく出す (読み直している間は回る輪、読めなかったときは「更新できません」)。
  更新するのは、アプリを開いたとき・閉じたとき、端末が起きている間の約 5 分おき (画面を消していた間の分は、画面を点けたときに届く)、
  WorkManager の 15 分おき。即時のプッシュ (FCM) は無い。
- 読み取りだけ。バックエンドの API (`amon lan on` で外に出る読み取り用のパス) を Bearer トークン付きで読む。

## 構成

```
mobile/
├── shared/       Kotlin Multiplatform。API の型とパース、Ktor の API、URL の補完、定期取得、エラーの言い分け、
│                 天気の表示、月ごとのまとめ (節約・Transfer の数え方)
│   ├── commonMain    共通ロジック
│   ├── androidMain   OkHttp エンジン、DataStore への保存
│   └── iosMain       Darwin エンジン、NSUserDefaults への保存
├── sharedUi/     Compose Multiplatform の画面 (設定・いま・月ごと)、ViewModel、Preview
│   └── iosMain       MainViewController() (iOS アプリから呼ぶ入口)
├── androidApp/   Android の入れ物 (MainActivity)、Glance のウィジェット、WorkManager
├── iosApp/       iOS の入れ物 (SwiftUI + Xcode プロジェクト)。SharedUi framework の MainViewController() を表示する
└── screenshots/  Preview のスクリーンショット (android/ と ios/)、シミュレータで起動した画面 (ios-app/)
```

バージョンは `gradle/libs.versions.toml` にまとめてある (AGP 9.5.1 / Kotlin 2.4.21 / Gradle 9.9.1 / Ktor 3.6.1 /
Compose Multiplatform 1.12.2)。Material3 は Compose Multiplatform 1.12.2 のリリースノートが組み合わせとして指定している
`1.12.0-alpha03` (JetBrains 版の Material3 は alpha 番号で出ている)。
AGP 9 なので、shared は `com.android.kotlin.multiplatform.library` プラグインを使う。

## ビルド

Android Studio で `mobile/` を開くか、コマンドで:

```bash
cd mobile
./gradlew :androidApp:assembleDebug      # APK: androidApp/build/outputs/apk/debug/androidApp-debug.apk
./gradlew :shared:testAndroidHostTest    # shared のユニットテスト (パース、天気、月ごとのまとめ、Transfer など)
./gradlew :androidApp:installDebug       # つないだ端末に入れる
```

- JDK 17 以上が要る (Android Studio 同梱の JBR でよい)。
- `local.properties` の `sdk.dir` に Android SDK の場所を書く (Android Studio で開けば自動で作られる)。
- `./gradlew check` / `allTests` は iOS (Kotlin/Native) までビルドしようとするので、Android だけなら上のタスクを使う。

## Preview とスクリーンショット

画面の Preview は `sharedUi/src/commonMain/.../Previews.kt` にある (見本の値は `/status` / `/api/weather-hourly` / `/api/daily` の形に合わせた `PreviewSamples`)。
Android Studio の Preview でも見られるほか、同じ Preview を両 OS で描いて画像にできる:

```bash
./gradlew :androidApp:recordRoborazziDebug              # → screenshots/android/*.png (Robolectric)
./gradlew :sharedUi:recordRoborazziIosSimulatorArm64    # → screenshots/ios/*.png (iOS シミュレータ。Xcode が要る)
```

- 一覧は `screenshotPreviews` (Previews.kt)。Preview を足したらここにも足すと、両 OS の画像が増える。
- Preview ではダイナミックカラーを切っている (`AnkerTheme(dynamicColor = false)`) ので、両 OS で同じ配色になる。
- iOS は iPhone 15 相当 (393×852pt @3x) で描く。Android は 411×891dp @xxhdpi。
- iOS のテストが `dyld_sim mmap() of segment failed` で落ちたら、Xcode 更新直後の CoreSimulator の入れ替えが原因のことがある。もう一度流すと通った。
- ホーム画面ウィジェット (Glance) はこの仕組みの対象外。

## スマホで見るまでの手順

### 1. 記録している Mac で (1 回だけ)

```bash
amon lan on      # 外 (Tailscale / LAN) から読めるようにする。読み取りだけ許可される
amon token new   # トークンを作る (もうあれば `amon token` で表示)
```

`amon lan on` の出力に `外出先用 URL (Tailscale): http://100.x.y.z:19877` が出る。この IP とトークンを使う。

### 2. スマホに Tailscale を入れる

1. Google Play から **Tailscale** を入れ、Mac と**同じアカウント**でログインする。
2. Tailscale を「接続」にする。Mac 側も Tailscale がオンになっていること。
3. (任意) MagicDNS が有効なら、IP の代わりに Mac の名前 (例: `my-mac` や `my-mac.tailXXXX.ts.net`) も使える。

### 3. アプリに入れる

初回起動の「接続先の設定」で:

| 項目 | 入れるもの |
|---|---|
| ローカル | 同じ Wi-Fi で届くアドレス (例: `my-mac.local`)。空欄でもよい |
| グローバル | `100.x.y.z` (手順 1 の Tailscale IP) か MagicDNS 名。空欄でもよい |
| トークン | Mac で `amon token` を実行して表示された値。Mac 側でトークンを作っていなければ空欄 |

ローカルとグローバルはどちらか片方だけでもよい。`http://` と `:19877` は省略できる (`amon remote` と同じ補完)。
両方あるときはメニューバーアプリと同じく、ローカルを先に試し (2 秒で諦める)、届かなければグローバルで読む。
グローバルの間も 30 秒おきにローカルを試し、届けば戻す。401 / 403 のときは別の経路でも同じなので切り替えない。
前のバージョンで 1 つだけ入れていた接続先は、Tailscale (`…ts.net` / `100.x`) ならグローバル、それ以外はローカルに移る。

「接続を確認して保存」を押すと、その場で `/status` を読んで確かめる。

- **401 (トークンが違う)** / **403 (断られた)** のときは保存しない。
- つながらないときは、`amon remote` と同じく設定だけ保存して、後で読み直す。

### 4. ウィジェットを置く

ホーム画面を長押し → ウィジェット → **Anker Monitor / Anker 残量**。
更新されるのは次のとき。どれも端末の省電力で遅れることがある。

- アプリを開いたとき・閉じたとき
- 端末が起きている間の約 5 分おき。画面を消していた間の分は、画面を点けたときに届く
- 15 分おき (WorkManager の最短間隔)

ホーム画面が表示されたことは Android のアプリからは分からないので、ホーム画面を開いた瞬間に読み直すことはできない。
画面を点けたときとアプリを閉じたときの更新が、その代わりになる。

一番下に、最後に読めた時刻を小さく出す (前の日の値なら日付つき)。読み直している間は時刻の右で輪が回り、
読めなかったときは「更新できません · 09:05 の値」のように、最後に読めた値と時刻を残して表示する。

## 表示されないとき

アプリのエラー表示は、メニューバーアプリ (`AnkerMonitor.swift` の `fetch()`) と同じ分け方になっている。

| 表示 | 確認すること |
|---|---|
| トークンが違います | Mac で `amon token` を実行し、表示された値を入れ直す |
| 〜に断られました (403) | Mac で `amon lan on` になっているか |
| 記録している Mac に接続できません | スマホと Mac の Tailscale がオンか、Mac がスリープしていないか |

- 平文 HTTP は `androidApp/src/main/res/xml/network_security_config.xml` の `base-config` で許可している。
  Android 9 以降は cleartext が既定で禁止なので、これが無いと Tailscale の `http://100.x...` が読めない
  (macOS 版でも ATS が同じ理由で拒否して何も表示されない不具合があった)。
- トークンは端末内の DataStore に平文で保存する (読み取り専用のトークンなので、暗号化はしていない)。

## iOS のビルド

`iosApp/iosApp.xcodeproj` を Xcode で開き、スキーム `iosApp` を選んで iPhone シミュレータ (または実機) で Run する。
コマンドでシミュレータ向けにビルドするなら:

```bash
cd mobile/iosApp
xcodebuild -project iosApp.xcodeproj -scheme iosApp -configuration Debug \
  -destination 'generic/platform=iOS Simulator' -derivedDataPath build/DerivedData build
open -a Simulator   # シミュレータを起動しておく (Xcode の Window > Devices and Simulators でも可)
xcrun simctl install booted build/DerivedData/Build/Products/Debug-iphonesimulator/AnkerMonitor.app
xcrun simctl launch booted app.ankermonitor.ios
```

- Kotlin 側は Xcode のビルドフェーズ「Compile Kotlin Framework」が `./gradlew :sharedUi:embedAndSignAppleFrameworkForXcode` を呼んで作る
  (KMP 標準の組み込み方)。出力は `sharedUi/build/xcode-frameworks/<構成>/<SDK>/SharedUi.framework` で、
  `FRAMEWORK_SEARCH_PATHS` と `-framework SharedUi` でリンクする。static framework なので Embed は不要
  (Gradle のログで `embedAndSignAppleFrameworkForXcode SKIPPED` と出るのは正常)。
- Run Script はログインシェルの設定を読まない。`JAVA_HOME` が無ければ Android Studio 同梱の JBR
  (`/Applications/Android Studio.app/Contents/jbr/Contents/Home`) を使う。ほかの JDK を使うなら Xcode を起動する環境で `JAVA_HOME` を設定する。
- `local.properties` (Android SDK の場所) も要る。Gradle が Android のプラグインも読み込むため。
- `ENABLE_USER_SCRIPT_SANDBOXING = NO`。Xcode のスクリプト用サンドボックスが有効だと Gradle がプロジェクト外に書けず失敗する。
- シミュレータは Apple Silicon (arm64) だけ。`sharedUi` が `iosArm64` / `iosSimulatorArm64` しか出さないので、x86_64 は除外している。
- 最低 iOS は 18.5。Compose Multiplatform 同梱の ICU が iOS 18.5 向けにビルドされていて、それより下にするとリンカが警告を出す。
- 実機で動かすときは Xcode の Signing & Capabilities で自分の Team を選ぶ (プロジェクトには Team を入れていない)。
- iOS も ATS が平文 http を拒否するので、`iosApp/iosApp/Info.plist` に `NSAppTransportSecurity` / `NSAllowsArbitraryLoads` を入れている
  (Tailscale の `http://100.x...` を読むため)。
- スマホ側の Tailscale は App Store の **Tailscale** を入れて、Mac と同じアカウントでログインする (手順 2 と同じ)。
- ウィジェット (WidgetKit) はまだ無い。Glance は Android 専用なので、iOS では別に作る必要がある。
