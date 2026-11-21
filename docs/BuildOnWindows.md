# Windows でのビルド

製品のビルドと配布物の手順は未整備・未検証。

## 開発用 Python ハーネス

画像の結合試験・試験画像生成など、一部の開発用スクリプトに Python を使う。通常の製品ビルドに Python は不要。この節は Windows PowerShell でプロジェクトルートから実行する例で、ネットワークが必要。Python 3.12 は例であり、全スクリプトとの互換性は未検証。

[uv の公式インストーラー](https://docs.astral.sh/uv/getting-started/installation/)で uv をローカルに置き、Python 本体と仮想環境もプロジェクト内に作る。インストーラーの内容と取得元を確認してから実行する。

```powershell
$env:UV_UNMANAGED_INSTALL = "$PWD\.tools\uv"
irm https://astral.sh/uv/install.ps1 | iex
$env:UV_PYTHON_INSTALL_DIR = "$PWD\.tools\python"
& .\.tools\uv\uv.exe python install 3.12
& .\.tools\uv\uv.exe venv --managed-python --python 3.12 .venv
.\runPython.bat --version
```

Pillow が必要な画像試験を行う場合は、次でこの仮想環境に追加する。バージョンは固定していない。試験画像の再生成では Pillow やコーデックの版で結果が変わり得るため、各試験の説明を確認する。

```powershell
& .\.tools\uv\uv.exe pip install --python .\.venv\Scripts\python.exe Pillow
.\runPython.bat -m PIL
.\runPython.bat scripts\check_tracked_path_collisions.py
```

`runPython.bat` は `.venv\Scripts\python.exe` に引数を渡す。仮想環境の有効化は不要。`UV_PYTHON_INSTALL_DIR` は現在の PowerShell のみの設定なので、別のシェルで uv から Python を追加・再作成する場合は上記の設定を再実行する。uv のダウンロードキャッシュは既定ではプロジェクト外に置かれる。`.tools/` と `.venv/` は Git 管理せず、Windows と Linux の間で共有せずそれぞれ作る。試験によっては Pillow 以外の OS ツールや画面環境が必要で、Linux 専用の試験もある。詳細は [自動試験計画](自動試験計画.md) を参照。

この手順は Windows 実機で未検証。

試験スクリプトの実行方法は [開発用 Python の実行](../README.md#開発用-python-の実行) を参照。
