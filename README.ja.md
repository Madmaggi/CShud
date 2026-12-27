# CSHUD

[English](README.md) | **日本語**

Hypixel SkyBlock のダンジョン用の、クライアント専用 Fabric MOD です。ダンジョンの HUD を、Counter-Strike 2 風の見た目で 1 つにまとめます。CS2 を持っていれば、CS2 の見た目と音も使えます。

開発中です。Valve、Hypixel、Mojang の公式のものではなく、承認も受けていません。

## できること

- **HUD**：体力、マナ、ホットバー、マップ、経過時間、チーム、スコア、パズル、区間タイム、チャット、ボスの体力。どの部品も、消す、動かす、大きさを変えることができます。
- **知らせ**：300 スコア、Blood Room の敵、マスクと Phoenix ペットの無敵時間。
- **7 階**：ボスのタイマー、端末、Leap、ドラゴン。
- **CS Items**：選んだアイテムを、手に持ったときに CS2 の武器の見た目にします。
- **アバターと音**：CS2 のキャラクター、足音、武器の音、ラウンドの演出。

ダンジョンの中で動きます。CS Items は、SkyBlock 全体で表示することもできます。

## Hypixel で使う前に

CSHUD が変えるのは、自分の画面だけです。サーバーへは何も送らず、操作の代わりもしません。

ただし、スコア、タイマー、人数など、MOD が自分で計算した内容を出す部分は、Hypixel の MOD の規約では**グレー**です。最初からオンのものもあります。[Hypixel の規約](https://support.hypixel.net/hc/en-us/articles/6472550754962-Hypixel-Allowed-Modifications)を読み、使わないものはオフにしてください。使うのは自己責任です。

## 入れ方

1. Minecraft 26.2 に、[Fabric Loader](https://fabricmc.net/use/) 0.20.1 以降を入れます。
2. `mods` フォルダに、[Fabric API](https://modrinth.com/mod/fabric-api) と CSHUD の jar を入れます。
3. ほかの MOD の同じ HUD をオフにします。オフにしないと二重に出ます。

| コマンド | |
|---|---|
| `/cshud` | 設定 |
| `/csitem` | CS Items |
| `/cshud gui` | HUD の位置と大きさ |
| `/cshud on`、`/cshud off` | MOD 全体 |

設定を開くキーは、Minecraft の操作設定で割り当てられます。

## CS2 のモデルと音

Valve の著作物なので、**入っていません**。なくても MOD は動きますが、アバター、CS Items、CS2 の音と絵は使えません。

CS2 を持っていれば、自分の CS2 から取り出せます。CS2 のファイルは読むだけです。取り出したものは、ほかの人に配らないでください。

必要なもの：Windows、[Python 3](https://www.python.org/)、[Blender](https://www.blender.org/) 5.0、[Source 2 Viewer](https://github.com/ValveResourceFormat/ValveResourceFormat/releases) のコマンドライン版（21.2 で確認）。

このリポジトリのフォルダで、次を上から順に実行します。最初の 4 行は、自分の環境の場所に直してください。

```powershell
$cli = "C:\path\to\Source2Viewer-CLI.exe"
$blender = "C:\Program Files\Blender Foundation\Blender 5.0\blender.exe"
$game = "C:\path\to\Counter-Strike Global Offensive\game\csgo"
$minecraft = "C:\path\to\your\game\folder"

py tools/prepare_assets.py $cli "$game\pak01_dir.vpk"
& $blender -b --factory-startup -P tools/prepare_victory.py -- $cli $game
& $blender -b --factory-startup -P tools/prepare_surfaces.py
& $blender -b --factory-startup -P tools/prepare_skins.py -- $cli "$game\pak01_dir.vpk"
py tools/prepare_settings.py $cli "$game\pak01_dir.vpk"
py tools/prepare_alerts.py $cli "$game\pak01_dir.vpk"
py tools/prepare_scope.py $cli "$game\pak01_dir.vpk"
py tools/prepare_masks.py

Copy-Item assets-local\ready "$minecraft\csmodels" -Recurse
```

数分かかり、約 900 MB 使います。`$minecraft` は、`mods` フォルダがある場所です。終わったら、ゲームを起動し直します。

この手順では、Mimic の通知に絵が出ません。鍵と祝福の札には、CS2 の印を使います。自分の絵を使いたいときは、`tools/prepare_mimic.py` と `tools/prepare_icons.py` を見てください。

## ビルド

JDK 25 を `JAVA_HOME` に設定して、実行します。

```powershell
.\gradlew.bat build
```

jar は `build/libs` にできます。

## 参考にした MOD

ダンジョンの情報の見分け方は、[Odin](https://github.com/odtheking/Odin)、[NoammAddons](https://github.com/Noamm9/NoammAddons)、[Skyblocker](https://github.com/SkyblockerMod/Skyblocker)、NoFrills、[Skytils](https://github.com/Skytils/SkytilsMod) を参考にしました。これらのコードは入っていません。

## ライセンス

コードは [MIT ライセンス](LICENSE)です。字体の Barlow は [SIL Open Font License](src/main/resources/assets/cshud/font/barlow_license.txt) です。どちらも、CS2 から取り出したものには当てはまりません。
