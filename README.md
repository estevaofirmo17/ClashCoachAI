# Clash Coach AI — MVP 0.1.0

Projeto Android inicial para Redmi Note 14 4G (8 GB RAM).

## O que esta versão faz
- Solicita permissão Android para exibir janela flutuante.
- Solicita autorização explícita do Android para captura de tela.
- Inicia serviço em primeiro plano com notificação persistente.
- Abre painel flutuante sobre outros aplicativos.
- Consome os quadros capturados sem salvar imagens.

## O que ainda NÃO faz
- Não reconhece automaticamente cartas, tropas ou elixir.
- Não calcula recomendações táticas ainda.
- Não controla toques nem joga automaticamente.
- Não é uma versão final pronta para partidas competitivas.

## Como gerar o APK
1. Abra esta pasta no Android Studio (versão recente).
2. Aguarde a sincronização do Gradle.
3. Selecione Build > Build Bundle(s) / APK(s) > Build APK(s).
4. O APK de depuração será gerado em `app/build/outputs/apk/debug/app-debug.apk`.

Requisitos: Android SDK Platform 35, JDK 17 ou superior e conexão para baixar as dependências Gradle.

## Observações
A captura usa MediaProjection e exige consentimento do usuário. O Android pode solicitar nova autorização em cada sessão. A janela flutuante depende da permissão especial "Exibir sobre outros apps".

## Build without a computer (GitHub Actions)

This repository includes `.github/workflows/build-apk.yml`.
1. Create a GitHub account and a **public** repository (the source code will be public).
2. Upload the contents of this ZIP to the repository root (not the ZIP file itself).
3. Open the repository's Actions tab and enable Actions if asked.
4. Choose "Build Clash Coach AI APK" > "Run workflow".
5. When the run finishes successfully, open it and download the `ClashCoachAI-debug-apk` artifact.
6. Extract the downloaded artifact ZIP and install `app-debug.apk`.

GitHub Actions standard hosted runners are free for public repositories. Do not add passwords, signing keys, personal data, or API tokens to this repository.

This workflow builds a debug APK. It is a prototype, not a production release.
