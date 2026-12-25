# Contrato da Camada de Telas (`ui/screens`)

Esta camada contém exclusivamente composables de interface e estado local de tela. **Regra obrigatória:** cada arquivo deve ter **uma única responsabilidade / uma única tela ou componente reutilizável**.

## Inventário de Componentes

| Arquivo | Responsabilidade Única |
|---|---|
| `HomeScreen.kt` | Painel inicial, Portal FTP Express (botões QR discretos) e resumo de armazenamento |
| `MediaHubScreen.kt` | Hub da aba **Mídia** (Vídeos, Músicas, Imagens, Documentos) |
| `ToolsHubScreen.kt` | Hub da aba **Ferramentas** (Armazenamento, FTP, Cofre, Comparador, APKs) |
| `HubComponents.kt` | Cards reutilizáveis (`HubMediaCard`, `HubToolItem`, `CollapsibleSection`) |
| `ExplorerScreen.kt` | Explorador com abas, breadcrumb, `ExplorerClipboard`, `navigateUpOrRoot()` e busca |
| `CategoryBrowserScreen.kt` | Navegador filtrado por categoria (Pastas / Todos) |
| `SortMenuDialog.kt` | Modal **Ordenar por...** com 8 critérios reutilizado em Explorador e FTP |
| `FtpHostScreen.kt` | Servidor FTP (Host) dedicado com IP/porta/credenciais e layout 2 colunas para TV |
| `FtpClientScreen.kt` | Cliente FTP/FTPS persistente (`FtpClientSession`), seleção/D-pad e roteamento por tipo |
| `FtpClientDialogs.kt` | Diálogos modais do cliente FTP (excluir, criar pasta, renomear, confirmar saída) |
| `ExplorerDialogs.kt` | Diálogos modais do Explorador (novo item, renomear, tag de cor, lixeira, detalhes/hash) |
| `VideoPlayerDialogs.kt` | Diálogos e sheets do player de vídeo (capítulos, faixas, playlist, velocidade, sleep, detalhes) |
| `FtpRemoteDialogs.kt` | Diálogos remotos FTP (Detalhes com URL HTTP e pré-visualização de imagem em RAM) |
| `FtpConfigDialog.kt` | Diálogo **FTP / FTPS** (Host, Porta, TLS, Usuário, Senha, Anônimo, Mais) |
| `QrScannerScreen.kt` | Leitor de QR Code (câmera/galeria) e entrada manual de URL FTP |
| `StorageAnalyzerScreen.kt` | Analisador de uso de espaço por categoria e maiores arquivos |
| `DuplicatesScreen.kt` | Buscador e removedor de arquivos duplicados via SHA-256 |
| `CacheCleanerScreen.kt` | Limpador de cache direto com **Selecionar tudo / Desmarcar** |
| `ApkFinderScreen.kt` | Radar de APKs com caminho completo e botão **Abrir pasta** |
| `AppManagerScreen.kt` | Gerenciador de apps instalados com extração direta para `Downloads/` |
| `TextEditorScreen.kt` | Editor/leitor de texto e código com preview HTML e rolagem D-pad na TV |
| `ArchiveBrowserScreen.kt` | Navegador de compactados (ISO, ARJ, LZ4, split) e teste de integridade |
| `CompressDialog.kt` | Diálogo de compactação (`ZIP`, `7Z`, `TAR`, `GZ`, `BZ2`, `XZ`, `LZ4`) |
| `FileIconHelper.kt` | Ícones e cores dedicados por extensão de arquivo |
| `StorageBreakdownBar.kt` | Barra horizontal segmentada de uso por categoria |
| `FolderPickerDialog.kt` | Seletor de pasta de destino reutilizável |
| `PrivateVaultScreen.kt` | Cofre privado protegido por PIN |
| `FolderCompareScreen.kt` | Comparador recursivo de pastas (tamanho/SHA-256) |
| `FavoritesTagsScreen.kt` | Gerenciador de favoritos e etiquetas coloridas |
| `SettingsScreen.kt` | Configurações (Tema, Idioma, Ocultos, FTP e backup JSON) |
| `AboutScreen.kt` | Informações da versão, arquitetura e licenças |
| `VideoPlayerScreen.kt` | Player de vídeo com auto-hide 4s, capítulos reais embutidos, legendas `.srt`/`.vtt` e D-pad TV |
| `MusicPlayerScreen.kt` | Player de músicas (local + stream FTP), capa embutida da TAG, letras `.lrc` e D-pad TV |
| `MusicQueueSheet.kt` | Fila de reprodução com arrastar/soltar, remover, limpar e playlists `.m3u` |
| `TrashScreen.kt` | Lixeira interna com restaurar, excluir definitivamente e esvaziar |
| `BatchRenameDialog.kt` | Diálogo de renomeação em lote com prévia ao vivo |
| `ImageEditorScreen.kt` | Visualizador leve de imagem com zoom, rotação de preview e detalhes (sem modo de edição) |
| `EpubReaderScreen.kt` | Leitor EPUB com capítulos, temas, marcações e navegação D-pad na TV |
| `PdfViewerScreen.kt` | Leitor PDF com grifos persistentes, exportação `-grifado.pdf` e navegação D-pad na TV |
| `TvCastScreen.kt` | Controle remoto de transmissão DLNA/Web TV |

## O que NÃO pertence a esta camada

- Protocolos de rede (`ftp/`, `cast/`), parsing de arquivos compactados (`archive/`), persistência JSON (`data/`), widgets (`widget/`) ou varreduras de disco (`storage/`).
