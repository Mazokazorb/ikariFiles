# IkariFiles

Gerenciador de arquivos Android & Android TV offline-first, leve, sem anúncios e modular (`com.mazokazorb.ikarifiles`), construído com Jetpack Compose + Material 3 (`minSdk = 26`, `targetSdk = 35`, `compileSdk = 35`).

## Novidades da v2.11.0 (`versionCode = 40`)

- **Auditoria & correções de código**:
  - Zero warnings de compilação: substituído `Icons.Rounded.DriveFileMove` por `Icons.AutoMirrored.Rounded.DriveFileMove` em `ArchiveBrowserScreen.kt` e suprimido aviso legado do `Virtualizer` em `AudioFxManager.kt`.
  - Deep-links de **widgets** agora funcionam também com o app já aberto em segundo plano (`MainActivity.onNewIntent` → `pendingIntentRoute`).
  - Limpeza automática de arquivos temporários em `cacheDir/ftp_preview/` com mais de 24h ao iniciar o app.
  - Removido parâmetro legado `onPlayVideo` não utilizado em `FtpClientScreen.kt`.
  - Documentação (`README.md` e `ui/screens/README.md`) atualizada para refletir a arquitetura real.

## Resumo das versões v2.9.0 – v2.10.4

- **Widgets de tela inicial (4)**: `FtpToggleWidgetProvider` (1×1 com LED verde brilhante `#22E58B` sincronizado instantaneamente com `FtpServerService`), `FtpStatusWidgetProvider` (3×1 com IP:porta + LED), `StorageShortcutsWidgetProvider` (4×1 barra de espaço + atalhos `Arquivos` / `Limpar Cache` / `FTP Host`) e `MusicMiniWidgetProvider` (4×1 mini player com anterior/play-pause/próxima).
- **FTP Host & Cliente completos**:
  - `FtpClientSession` singleton preserva conexão, proxy de stream e pasta atual ao abrir vídeos, músicas, PDFs, EPUBs, textos ou APKs pelo FTP.
  - Roteamento dedicado por tipo de arquivo (`VideoPlayer`, `MusicPlayer` via stream, `PdfViewer`, `EpubReader`, `TextEditor`, visualizador de imagem em RAM e instalação direta de `.apk`/`.apks`/`.xapk`/`.apkm`).
  - `FtpStreamProxy` (HTTP Range 206 em RAM local), `MediaHttpServer` (stream + legendas `.srt`/`.vtt` + interface web `/browse`), `FtpDiscovery` (UDP `21220`), `NOOP` keep-alive, `WifiLock` + `WakeLock`, e botão rápido de **Reconectar ao último FTP**.
  - Botões **Gerar QR** e **Ler QR** compactos e discretos no Portal FTP Express.
- **Experiência Android TV & Leitores**:
  - `VideoPlayerScreen`: controles ocultam automaticamente após **4s**, `FLAG_KEEP_SCREEN_ON` (impede protetor de tela da TV), navegação completa por D-pad, parser puro-Kotlin de capítulos embutidos (`VideoChapterParser` para MKV/WebM EBML e MP4/M4V/MOV `chpl`, usando capítulos de 10 min apenas quando não houver capítulos reais ou marcadores), botões de pular capítulo ao lado do Play e encerramento automático do `MusicEngine` ao abrir vídeo.
  - `MusicPlayerScreen`: capa embutida da TAG (`artworkData` do ExoPlayer para streams FTP e arquivos locais + `MediaMetadataRetriever` local), stream HTTP direto (`MusicEngine.playStreamUrl`), controles por D-pad e parada automática de stream FTP ao voltar na TV.
  - `PdfViewerScreen`, `TextEditorScreen` e `EpubReaderScreen`: navegação fluida por controle remoto (D-pad / PageUp / PageDown).
  - `ImageEditorScreen`: simplificado para visualizador leve com zoom (modo de edição removido).
  - `tvFocusHighlight` padronizado (silhueta `IkariTeal` `2.5.dp`) em todas as telas principais e `AudioFxScreen`.
- **Explorador de Arquivos**:
  - `ExplorerClipboard` singleton mantém Copiar/Recortar vivo mesmo ao sair da pasta de arquivos descompactados ou trocar de aba.
  - `navigateUpOrRoot()` compara caminhos canônicos contra `/storage/emulated/0` e pula pastas pai sem leitura (ex.: `Android/data` ou pastas privadas).
  - Menu **Ordenar por...** com 8 modos (`SortMenuDialog.kt`), botão de raiz `0` (casinha) e re-toque na aba **Arquivos**.

## Arquitetura Modular

```text
app/src/main/java/com/mazokazorb/ikarifiles/
├── MainActivity.kt              # Roteamento, barra/rail TV, mini-player e intents de widgets
├── audio/                       # MusicPlaybackService, MusicEngine, AudioFxManager, EqQuickTileService
├── archive/                     # ArchiveManager, ArchiveSplitHelper, IsoReader
├── cast/                        # TvCastServer (HTTP Range 206 + DLNA/DIDL-Lite + Web TV)
├── data/                        # PrefsStore e AnnotationStore
├── ftp/                         # FtpServer, FtpServerService, FtpClient, FtpClientSession, FtpStreamProxy, MediaHttpServer, FtpDiscovery, QrHelper
├── model/                       # AppRoute, FtpConfig, FtpRemoteEntry, FileCategory
├── storage/                     # StorageTools, FileSearchHelper, TrashManager
├── widget/                      # IkariWidgets (4 AppWidgetProviders + IkariWidgetUpdater)
├── ui/theme/                    # Tema Material 3 (Claro / Escuro / OLED) e TvSupport (tvFocusHighlight)
├── ui/screens/                  # 1 tela/componente por arquivo (ver README da camada)
└── util/                        # FormatUtils, PdfTextExtractor, SplitApkInstaller, ThumbnailLoader, VideoChapterParser
```

## Build

Requer **JDK 17** e **Android SDK 35** (`compileSdk = 35`, `minSdk = 26`, `targetSdk = 35`):

```bash
/home/spark/tools/gradle/bin/gradle testDirectDebugUnitTest lintVitalDirectRelease assembleDirectRelease --no-daemon
```

- **Assinatura**: keystore local (`androiddebugkey`) via APK Signature Scheme v2.
- **Otimização**: R8 (`isMinifyEnabled = true`) e `isShrinkResources = true`.
- **Limitação conhecida**: criação de `.7z` via Apache Commons Compress não suporta criptografia AES-256 (use `.zip` para arquivos protegidos por senha).
