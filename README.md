# Clash Coach AI — 0.7.0

Projeto Android experimental de análise visual de replays do Clash Royale.
Não oficial; não afiliado à Supercell. Não controla o jogo.

## Funcionalidades

- Captura de tela autorizada pelo Android (MediaProjection).
- Painel flutuante ajustável, leitura visual de cartas calibradas, elixir de replay,
  histórico de gastos e minimapa de movimento.
- Calibração manual de tropas preservada como alternativa.
- Detector neural ONNX opcional, executado localmente em dispositivo ARM64,
  em tarefa separada, com rastros temporários e confiança de detecção.

## Modelo neural

O arquivo do modelo **não faz parte deste repositório**. Para uso pessoal,
importe o pacote `ClashCoachAI_Modelo_neural_0.7.0.zip` na tela inicial.
O aplicativo valida o tamanho e SHA-256 do modelo antes de armazená-lo.
Depois, inicie a captura, abra um replay, ligue Replay nas opções do painel
e selecione IA neural (replay). Não é preciso recalibrar as cartas.

Modelo de origem: https://huggingface.co/SudhishNeel/clash-royale-detector
(v8, 174 classes), convertido para ONNX. O pacote separado contém atribuição,
informações de origem, condições de licença e script de conversão. O checkpoint
declara AGPL-3.0; a ficha pública informa licença "other", portanto confirme
direitos e requisitos de distribuição antes de publicar pesos ou APKs a terceiros.
O modelo não é afiliado à Supercell. As identificações são experimentais,
não cobrem todas as unidades recentes e não determinam a equipe pelo lado da arena.
O rastreador mostra apenas observações atuais, sem inventar tropas ocultas.

## Gerar APK

O workflow `.github/workflows/build-apk.yml` gera o APK de depuração pelo GitHub
Actions com a assinatura permanente já configurada. A versão 0.7.0 utiliza
ONNX Runtime Android 1.23.2; não inclui os pesos neurais no APK.
