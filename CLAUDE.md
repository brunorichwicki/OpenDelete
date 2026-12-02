# OpenDelete — Arquitetura e Diretrizes (Galaxy S25 Ultra)

App Android nativo de uso pessoal para limpeza rápida da galeria no estilo Tinder:
arrastar para a esquerda marca para apagar, para a direita mantém. A exclusão efetiva
acontece em lote, pela Lixeira do sistema, com uma única confirmação.

Este arquivo é a referência para qualquer alteração (humano, Claude, Copilot ou outro agente).
Ler as seções 2 e 10 antes de mexer em código.

---

## 1. Stack e alvo

| Item | Escolha |
|---|---|
| Linguagem / UI | Kotlin 2.0.21, Jetpack Compose (BOM 2024.12.01), Material 3 |
| Tema | Escuro AMOLED, fundo `#000000` (já em `windowBackground`, sem flash branco) |
| SDK | `minSdk 33`, `targetSdk 35`, `compileSdk 35` |
| Build | AGP 8.7.3, Gradle 8.11.1 (Wrapper), KSP 2.0.21-1.0.28, JDK 17 |
| Persistência | Room 2.6.1 (KSP) + DataStore Preferences 1.1.1 |
| Imagens | Coil 3.0.4 (`coil-compose` + `coil-video`), **sem** módulo de rede |
| Arquitetura | MVVM, fluxo unidirecional (`StateFlow`), Coroutines |
| Background | WorkManager 2.9.1 (lembrete semanal local) |
| Pacote | `com.opendelete.app` (`applicationId` próprio, não conflita com o OpenRuler) |

As versões são as mesmas do OpenRuler (AGP, Kotlin, Compose BOM), que já compilou no
GitHub Actions. Room, KSP, Coil, DataStore e WorkManager são validados na Etapa 0.

---

## 2. Regra de Ouro — integridade dos arquivos (invariantes)

Qualquer PR que viole um item abaixo deve ser rejeitado.

1. **Manter nunca escreve no arquivo.** "Manter" grava apenas uma linha no Room
   (`status = KEPT`). Nenhuma chamada a `ContentResolver.update/insert/delete`,
   `openOutputStream`, `File.*` ou `MediaStore.createWriteRequest`.
2. **Apagar é só um estado.** O swipe para a esquerda grava `QUEUED_FOR_DELETE` no Room.
   Nada é removido do aparelho nesse momento.
3. **Exclusão efetiva só por `MediaStore.createTrashRequest(contentResolver, uris, true)`**,
   disparada pelo usuário na tela de Revisão do Lote. Proibido: `File.delete()`,
   `ContentResolver.delete()`, `createDeleteRequest()`.
4. **Só URIs vindas da MediaStore e da whitelist.** A lista enviada ao `createTrashRequest`
   é montada a partir de IDs `QUEUED_FOR_DELETE` que **ainda existem** na MediaStore
   **e** pertencem a um bucket permitido no momento do envio (revalidação na hora).
5. **Whitelist explícita de pastas.** Só são listadas mídias de buckets marcados pelo usuário.
   Excluídos sempre: pastas com qualquer segmento de `RELATIVE_PATH` iniciado por `.`,
   arquivos com `IS_PENDING = 1`, nomes iniciados por `.` e MIME fora de `image/*` / `video/*`.
6. **Sem rede.** Nenhuma permissão `INTERNET`. O manifesto remove explicitamente qualquer
   `INTERNET` injetada por dependência (`tools:node="remove"`), e o CI falha se o APK final
   declarar `INTERNET` (passo "Verify APK permissions").
7. **Permissões declaradas:** `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `POST_NOTIFICATIONS`.
   Permissões adicionadas automaticamente pelo WorkManager (ex.: `WAKE_LOCK`,
   `RECEIVE_BOOT_COMPLETED`) não dão acesso a rede; conferir a lista impressa no CI.
8. **Sem backup de dados do app** (`allowBackup="false"`): o histórico é local ao aparelho.

---

## 3. Arquitetura

```
ui (Compose)  ──eventos──▶  ViewModel  ──chama──▶  Repository  ──▶  Room / DataStore / MediaStore
     ▲                         │
     └──── StateFlow<UiState> ◀┘
```

Camadas e pacotes:

```
com.opendelete.app
├── OpenDeleteApp.kt            # Application: ImageLoader do Coil, canal de notificação
├── MainActivity.kt             # host de navegação, launcher de permissão e de IntentSender
├── di/AppContainer.kt          # injeção manual (sem Hilt: menos dependências e build mais rápido)
├── domain/                     # Kotlin puro, 100% testável na JVM
│   ├── model/                  # MediaItem, ReviewStatus, Bucket, SortOrder, UndoAction, CycleStats
│   ├── QueueLogic.kt           # filtragem, ordenação, reconciliação (funções puras)
│   └── UndoStack.kt            # pilha limitada (30)
├── data/
│   ├── media/MediaStoreSource.kt   # interface + impl (consulta buckets e mídias)
│   ├── db/                     # AppDatabase, ReviewedMediaEntity, UndoEntity, DAOs
│   ├── prefs/SettingsStore.kt  # DataStore
│   └── ReviewRepository.kt     # orquestra fila, ações, undo, lote, reconciliação
├── ui/
│   ├── theme/                  # cores AMOLED, tipografia
│   ├── onboarding/             # permissão + seleção de pastas
│   ├── deck/                   # tela de swipe, SwipeCard, ZoomableImage
│   ├── review/                 # grade da fila de exclusão
│   ├── done/                   # "Galeria 100% em dia"
│   └── settings/
└── work/WeeklyCheckWorker.kt   # contagem de novos itens + notificação
```

`MediaStoreSource` é uma interface para que o `ReviewRepository` seja testado com uma
implementação falsa em memória.

---

## 4. Modelo de dados

### `ReviewedMediaEntity` (tabela `reviewed_media`)

| Coluna | Tipo | Observação |
|---|---|---|
| `mediaStoreId` | `Long` PK | `MediaStore._ID` |
| `bucketId` | `String` | identificador estável da pasta |
| `bucketName` | `String` | `BUCKET_DISPLAY_NAME`, para exibição |
| `dateAdded` | `Long` | segundos (MediaStore) |
| `sizeBytes` | `Long` | |
| `mimeType` | `String` | distingue foto/vídeo na revisão |
| `status` | `String` | `KEPT`, `QUEUED_FOR_DELETE`, `TRASHED` |
| `reviewedAt` | `Long` | epoch ms |

`UNREVIEWED` **não é gravado**: é a ausência de linha. Desfazer = apagar a linha.

### `UndoEntity` (tabela `undo_stack`)

`seq` (PK autoincremento), `mediaStoreId`, `action` (`KEEP` | `QUEUE_DELETE`), `createdAt`.
Mantém no máximo 30 linhas (as mais antigas são podadas a cada inserção). Persiste entre
aberturas do app. Ações de lote enviadas à Lixeira **não** entram na pilha (recuperação
dessas é pela Lixeira do sistema).

### DataStore (`settings`)

`selectedBucketIds: Set<String>`, `includeVideos: Boolean`, `sortOrder: OLDEST_FIRST|NEWEST_FIRST`,
`onboardingDone: Boolean`, `reminderEnabled`, `reminderDayOfWeek`, `reminderHour`,
`reminderMinute`, `cycleStartedAt: Long`.

---

## 5. Algoritmos centrais

### 5.1 Montagem da fila (retomada automática)
1. Consultar a MediaStore (`MediaStore.Files`, volume externo) com:
   `MEDIA_TYPE` imagem (+ vídeo se habilitado), `BUCKET_ID IN (whitelist)`, `IS_PENDING = 0`.
   Projeção mínima: `_ID, BUCKET_ID, BUCKET_DISPLAY_NAME, DATE_ADDED, SIZE, MIME_TYPE,
   RELATIVE_PATH, DISPLAY_NAME, WIDTH, HEIGHT, DURATION`.
2. Descartar itens com pasta oculta ou nome oculto (regra 2.5).
3. Remover todos os IDs presentes no Room (qualquer status).
4. Ordenar por `DATE_ADDED` (desempate por `_ID`) conforme `sortOrder`.

Fotos novas tiradas entre aberturas entram naturalmente, pois não estão no Room.
Itens enviados à Lixeira somem da consulta padrão (a MediaStore oculta `IS_TRASHED = 1`).

### 5.2 Ações
- `keep(item)` → upsert `KEPT` + push undo.
- `queueDelete(item)` → upsert `QUEUED_FOR_DELETE` + push undo.
- `undo()` → pop; apaga a linha do Room; o item volta ao **topo** da fila da tela.
- Na Revisão: tocar alterna `QUEUED_FOR_DELETE` ↔ `KEPT` (resgatar / devolver à fila).

### 5.3 Reconciliação (ao abrir o app e antes de enviar o lote)
IDs `QUEUED_FOR_DELETE` que não existem mais na MediaStore são removidos do Room
silenciosamente (e da pilha de undo). Linhas `KEPT` e `TRASHED` não são tocadas.

### 5.4 Envio do lote à Lixeira
1. Reconciliar (5.3) e revalidar whitelist (2.4).
2. Montar URIs com `ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), id)`
   (imagens e vídeos no mesmo pedido).
3. `createTrashRequest(...)` → `PendingIntent` lançado via
   `ActivityResultContracts.StartIntentSenderForResult`.
4. `RESULT_OK` → marcar todos como `TRASHED` (com `reviewedAt` atual) e limpar a pilha de undo
   desses IDs. Cancelado → nada muda.

Sobre "ao encerrar a sessão": o Android não permite abrir a confirmação do sistema enquanto
o app fecha. Por isso, ao sair do Deck com fila > 0, aparece uma folha
"Enviar X itens para a Lixeira agora?"; e, ao reabrir, um banner lembra do lote pendente.

### 5.5 Ciclo e estatísticas
`cycleStartedAt` marca o início do ciclo. "Espaço liberado" = soma de `sizeBytes` com
`status = TRASHED` e `reviewedAt >= cycleStartedAt`. Ao concluir (fila = 0 e lote vazio),
a tela de conclusão mostra o resumo e, ao tocar em "Continuar", inicia novo ciclo.

---

## 6. UI e desempenho (120 Hz)

- **Swipe:** `pointerInput` próprio com `Animatable` para `offsetX`; leitura do offset
  apenas dentro de `graphicsLayer { }` (sem recomposição por quadro).
  - Limiar: 22% da largura **ou** velocidade de fling > 1.200 dp/s.
  - Ao cruzar o limiar: um háptico leve (`CLOCK_TICK`), uma vez por gesto.
  - Saída do card: `tween(110 ms)`, sem mola. Retorno ao centro (abaixo do limiar):
    `tween(90 ms)`.
  - Overlay vermelho/verde com alfa proporcional ao deslocamento (máx. 0,35).
- **Zoom:** com 2 dedos o gesto vira zoom/pan (escala 1×–5×); com escala > 1, o swipe lateral
  fica desativado. Toque duplo alterna 1× ↔ 2,5×. Soltar com escala ≈ 1 volta ao modo swipe.
- **Decodificação:** `ImageRequest.size(larguraTela, alturaTela)` com `Precision.INEXACT`;
  nunca resolução original. Bitmaps de hardware ativados (menos heap Java).
- **Pre-fetch:** a cada mudança do item atual, enfileirar as **próximas 4** requisições com o
  mesmo tamanho e a mesma `memoryCacheKey` usada pelo card, para acertar o cache de memória.
- **Cache:** um único `ImageLoader` no `Application`, cache de memória em 25% do heap,
  sem cache de disco (conteúdo é local) e sem fetcher de rede.
- **Vídeos:** o card mostra o primeiro quadro (`coil-video`) e um selo de duração; sem
  reprodução (fora do escopo).
- **Grade de Revisão:** `LazyVerticalGrid` 3 colunas, `key = mediaStoreId`, miniaturas
  decodificadas em ~256 px.
- Botões do rodapé: [Apagar] [Desfazer] [Manter], alvos ≥ 64 dp, ao alcance do polegar.
- Edge-to-edge: topo e rodapé respeitam `WindowInsets.statusBars` / `navigationBars`.

---

## 7. Permissões e acesso parcial

- Android 14+ oferece "Permitir acesso limitado" (seleção de fotos). Nesse caso só
  `READ_MEDIA_VISUAL_USER_SELECTED` é concedida. O app **exige acesso total** para listar
  pastas: detecta o acesso parcial e mostra como liberar o acesso total nas configurações.
- `POST_NOTIFICATIONS` só é pedida ao ativar o lembrete semanal.

---

## 8. Lembrete semanal (WorkManager)

- `PeriodicWorkRequest` de 7 dias, `initialDelay` calculado até o próximo dia/hora escolhido,
  `ExistingPeriodicWorkPolicy.UPDATE` ao mudar o horário. Sem restrição de rede.
- O worker consulta a MediaStore com a whitelist atual, conta itens não revisados e só notifica
  se a contagem for > 0. Toque na notificação abre o Deck.
- O horário real pode variar alguns minutos (Doze/otimização de bateria da Samsung); o WorkManager
  não garante hora exata.

---

## 9. Testes

Testes JVM (`app/src/test`), executados no CI antes do build (falha de teste = sem APK):

- `QueueLogic`: filtragem de IDs revisados, pastas/nomes ocultos, `IS_PENDING`, MIME, ordenação.
- `UndoStack`: limite de 30, ordem LIFO, desfazer keep e delete.
- `ReviewRepository` com `FakeMediaStoreSource` e DAOs falsos em memória:
  retomada após "reabrir", reconciliação, alternância na revisão, montagem do lote
  (revalidação de whitelist e existência), marcação `TRASHED` só em `RESULT_OK`.
- Cálculo do `initialDelay` do lembrete (dia/hora, virada de semana).

Fora do CI (validação manual no S25 Ultra, por etapa): gestos, 120 Hz, memória com fotos de
200 MP, confirmação da Lixeira.

---

## 10. Build, assinatura e CI

- Local: `./gradlew assembleDebug` (Windows: `.\gradlew.bat assembleDebug`) com JDK 17.
  APK em `app/build/outputs/apk/debug/app-debug.apk`.
- **Gradle Wrapper:** na primeira execução, o workflow gera `gradlew`, `gradlew.bat` e
  `gradle-wrapper.jar` (8.11.1) e os commita (`[skip ci]`). Depois disso, `git pull` no PC.
- **Assinatura estável:** `keystore/opendelete-debug.keystore.b64` (senha pública `android`)
  é decodificada pelo `app/build.gradle.kts` e pelo workflow. Chave só para teste.
  Diferente da chave do OpenRuler (apps independentes).
- `versionCode` = número da execução do workflow.
- Saídas do CI: release `latest-apk` (`OpenDelete-S25Ultra.apk`), artefato e `dist/`.
- Lição do OpenRuler: no Kotlin DSL do Gradle, usar `import java.util.Base64` no topo; o
  nome qualificado `java.util...` dentro do script não resolve.

---

## 11. Plano de implementação

Cada etapa termina com push, CI verde, instalação no S25 Ultra e checklist de aceite.

| Etapa | Entrega | Aceite |
|---|---|---|
| **0. Toolchain** | Gradle, Wrapper via CI, assinatura, workflow, tela preta "Etapa 0" | CI verde; APK instala; CI não lista `INTERNET` |
| **1. Domínio e dados** | Modelos, `QueueLogic`, `UndoStack`, Room, DataStore, `MediaStoreSource`, `ReviewRepository` + testes | Todos os testes JVM passam |
| **2. Onboarding** | Permissão (incl. acesso parcial), lista de pastas com contagem, vídeos on/off, ordenação | Pastas e contagens batem com a Galeria |
| **3. Deck** | Swipe 110 ms, overlays, háptico, botões, undo, pre-fetch, zoom, topo com metadados e pill da lixeira | Sem engasgo visível com fotos de 200 MP; fechar/reabrir retoma no item certo |
| **4. Revisão e Lixeira** | Grade, resgatar/devolver, `createTrashRequest`, reconciliação, folha ao sair | Teste com fotos descartáveis: 1 confirmação; itens recuperáveis na lixeira |
| **5. Conclusão e semanal** | Tela "100% em dia", estatísticas do ciclo, WorkManager, notificação | Notifica só com itens novos (testar com intervalo curto em debug) |
| **6. Configurações e polimento** | Pastas, vídeos, ordem, lembrete, "Resetar mantidas" (apaga só `KEPT`), revisão de desempenho | Checklist completo da Regra de Ouro |

---

## 12. Pontos a validar no aparelho

- **Lixeira da Samsung Gallery:** `createTrashRequest` usa a lixeira da MediaStore (itens
  expiram em cerca de 30 dias). Não está confirmado se esses itens aparecem na Lixeira do
  app Galeria da Samsung. Validar na Etapa 4 com uma foto descartável antes do uso real.
- **Limite de itens por pedido:** não há limite documentado conhecido; testar com lotes grandes
  (ex.: 500+) na Etapa 4.
- **Pastas com mesmo nome:** a whitelist usa `BUCKET_ID` (duas pastas "Camera" em locais
  diferentes são distintas); a UI mostra nome + caminho relativo.

---

## 13. Convenções

- Código e identificadores em inglês; textos da UI e comentários em português.
- Sem bibliotecas além das listadas na seção 1 sem justificar aqui.
- Toda mudança de fórmula/estado exige teste correspondente.
- Ao retornar o projeto como bundle `.txt`, usar `===== FILE_START: <caminho> =====` /
  `===== FILE_END: <caminho> =====` por arquivo, sem abreviar.
