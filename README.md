# Clash Coach AI — MVP 0.2.0

Projeto Android experimental para Redmi Note 14.

## O que esta versão faz
- Mantém a permissão Android para janela flutuante.
- Mantém a autorização explícita para captura de tela.
- Processa quadros recebidos pelo MediaProjection.
- Recorta e analisa quatro regiões fixas onde ficam as cartas da mão do jogador na interface vertical observada.
- Exibe no painel a quantidade de quadros analisados e as regiões lidas.
- Não salva os quadros nem os recortes.

## Limitações desta versão
- Ainda NÃO identifica o nome das cartas.
- Ainda NÃO diferencia automaticamente Valquíria Heroína ou Pirotécnica Evoluída.
- Ainda NÃO reconhece tropas, elixir, torres ou recomenda jogadas.
- O recorte usa posições proporcionais da interface e precisa ser validado no aparelho.
- Não controla toques nem joga automaticamente.

## Gerar APK
O workflow `.github/workflows/build-apk.yml` gera o APK de depuração pelo GitHub Actions.
