# Norte Financeiro

[![Android API 26+](https://img.shields.io/badge/Android-API%2026%2B-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)
[![Kotlin + Jetpack Compose](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![100% Offline](https://img.shields.io/badge/Privacidade-100%25%20Offline-0F766E)](#privacidade-e-seguran%C3%A7a)
[![Licença](https://img.shields.io/badge/Licen%C3%A7a-PolyForm%20Noncommercial%201.0.0-111827)](LICENSE)

O **Norte Financeiro** é um aplicativo Android gratuito e **100% offline**, feito para ajudar pessoas a organizarem suas finanças pessoais no dia a dia — com foco especial em quem recebe **por quinzena**, mas também funcionando com salário único ou renda variável. Sem conta, sem nuvem, sem anúncios e **sem permissão de internet**.

## Sobre o projeto

- **Intuito:** oferecer uma ferramenta simples, direta e privada para controlar dinheiro real, faturas de cartão de crédito, parcelamentos e metas, ajudando a evitar o endividamento sem entregar seus dados financeiros a terceiros.
- **Desenvolvimento via vibecode:** este projeto foi construído com **vibecode** (desenvolvimento assistido por IA), idealizado, direcionado e revisado por **Jotape**, com validação por testes unitários automatizados e testes práticos em emulador Android.
- **Código aberto (uso não comercial):** o código-fonte está disponível gratuitamente para quem quiser usar, estudar, aprender, modificar e compartilhar de graça sob a licença **[PolyForm Noncommercial License 1.0.0](LICENSE)**.

> [!CAUTION]
> **Proibição estrita de comercialização e monetização:** este projeto possui restrições rígidas contra qualquer uso comercial. **Eu (Jotape) não compactuo com nenhuma forma de monetização em cima do aplicativo ou do seu código** — isso inclui vender o app, publicar versões pagas, inserir anúncios, criar assinaturas/paywalls ou explorar comercialmente modificações derivadas dele. **Se qualquer forma de monetização for identificada e comprovada, tomarei as medidas legais cabíveis.**

---

## Capturas de tela

| Início (Claro) | Início (Escuro) | Crédito | Simulador |
| :---: | :---: | :---: | :---: |
| ![Início Claro](docs/screenshots/home_claro.png) | ![Início Escuro](docs/screenshots/home_escuro.png) | ![Aba Crédito](docs/screenshots/credito_claro.png) | ![Simulador Posso Parcelar](docs/screenshots/simulador.png) |

---

## Principais funcionalidades

- **Planejamento quinzenal ou mensal:** acompanhe entradas, saídas previstas, saldo realizado em conta e divisão automática entre a 1ª e a 2ª quinzena (com opção de salário único).
- **Orçamento por camadas:** distribua a renda disponível entre metas, essenciais e flexíveis, com acompanhamento por categoria e teto diário sugerido.
- **Aba Crédito completa:**
  - Múltiplos cartões com identidade visual por banco (sem uso de logotipos oficiais).
  - Limite usado considerando parcelas futuras, adiantamentos, estornos e crédito excedente entre faturas.
  - Operações com desfazer: **pagar fatura total**, **adiantar fatura aberta**, **pagamento parcial** (com alerta de rotativo e saldo restante na fatura seguinte), **reabrir fatura**, **estorno** e **antecipação de parcelas** (com ou sem desconto).
  - Prévia **"Vai cair em qual fatura?"** no lançamento, **simulador "Posso parcelar?"** (1x a 48x sem salvar nada) e **cobertura da fatura por quinzena** (com sugestão de reserva na quinzena anterior).
  - Projeção de parcelas futuras em **6m e 12m** e gestão de parcelamentos ativos.
- **Metas, reservas e dívidas:** histórico dedicado de aportes e resgates.
- **Relatórios:** visão por categoria, evolução e comparativo mensal (compras no crédito contadas uma única vez por categoria).
- **Lembretes locais por cartão:** notificações por vencimento de cada cartão com valor pendente, atualizadas automaticamente ao pagar ou editar.
- **Temas:** Sistema, Claro, Escuro, *Fishmans*, *Lark's Tongues* e *Beatrice*.
- **Widget na tela inicial** e **atalhos rápidos**.

---

## Privacidade e segurança

- **Zero permissão `INTERNET`:** seus dados nunca saem do aparelho.
- **Banco SQLite local** com migrações versionadas e transações atômicas.
- **Backup e restauração em `.json`** via seletor nativo do Android (SAF), compatível com backups anteriores.
- **Bloqueio por biometria / senha do aparelho** e **`FLAG_SECURE`** (proteção contra capturas na tela de recentes).
- **Modo ocultar valores (`R$ ••••`)** em telas, diálogos, gráficos (incluindo TalkBack), widget e notificações.

> [!NOTE]
> Como não há nuvem nem `allowBackup`, lembre-se de exportar periodicamente seu backup `.json` em **Configurações → Sistema → Backup dos dados**.

---

## Como instalar

### Android (`.apk`)
1. Acesse a aba **[Releases](../../releases)** deste repositório.
2. Baixe o arquivo `.apk` da versão mais recente.
3. Abra o arquivo no Android (API 26 / Android 8.0 ou superior) e permita a instalação a partir da origem, se solicitado.

### iPhone (iOS) e PC — Versão Web / PWA Gratuita
Sem precisar pagar a taxa da App Store nem ter Mac, o **Norte Financeiro** também funciona no iPhone, iPad e computador via **PWA 100% offline** (hospedada gratuitamente no GitHub Pages):

1. Acesse **[https://jcdiminci.github.io/norte-financeiro/](https://jcdiminci.github.io/norte-financeiro/)** pelo **Safari** no iPhone.
2. Toque em **Compartilhar** → **"Adicionar à Tela de Início"**.
3. O app ganha ícone próprio, abre em tela cheia e salva todos os dados apenas no aparelho (`IndexedDB`).

- **Compatível com o backup Android:** o arquivo `.json` (versão 8) exportado no Android pode ser restaurado diretamente na versão Web/iPhone (e vice-versa).
- **Para rodar localmente:**
  ```bash
  cd web
  npm install
  npm test
  npm run dev
  ```

---

## Como compilar e testar

**Pré-requisitos:** JDK 17 e Android SDK (`compileSdk 35`, `minSdk 26`).

```bash
# Rodar testes unitários (Robolectric + regras financeiras)
./gradlew testDebugUnitTest

# Gerar APK debug
./gradlew assembleDebug

# Gerar APK release com R8 (não assinado)
./gradlew assembleRelease
```

No Windows PowerShell, use `.\gradlew.bat` no lugar de `./gradlew`.

---

## Arquitetura resumida

- **`domain/model/`:** modelos imutáveis (`TransactionItem`, `CreditCard`, `CreditInvoicePayment`, `FixedBill`, `Goal`, etc.) com valores monetários em `BigDecimal`/centavos (`Long`).
- **`domain/rules/`:** regras financeiras puras e testadas (`CreditCardRules`, `MonthlySummaryRules`, `QuinzenaBudgetRules`, `BudgetRules`, `MonthRolloverRules`, `TransactionRules`).
- **`data/db/` e `data/store/`:** SQLite (`FinanceDbHelper`) + `FinanceStore` com persistência atômica, rollback em memória se o disco falhar e exportação/restauração JSON.
- **`ui/`:** Jetpack Compose + Material 3 + suporte a `360dp` e fonte ampliada (`1.3x`).

Mais detalhes de validação manual estão em [docs/TESTES_MANUAIS.md](docs/TESTES_MANUAIS.md).

---

## Aviso institucional

Nomes e cores de instituições financeiras exibidos na seleção de cartões são usados **apenas para identificação visual**. Este aplicativo **não possui vínculo, parceria ou afiliação** com nenhum banco, fintech ou emissora de cartão.

---

## Licença

Copyright (c) 2026 Jotape.

Este projeto é distribuído sob a **[PolyForm Noncommercial License 1.0.0](LICENSE)**:
- ✅ **Permitido:** usar, estudar, modificar, compilar e compartilhar gratuitamente para fins exclusivamente não comerciais.
- ❌ **Proibido:** vender, exibir anúncios, criar assinaturas/paywalls, redistribuir como produto pago ou utilizar o aplicativo/código para qualquer fim comercial ou monetização.

Qualquer monetização comprovada sobre este projeto ou seu código-fonte viola os termos da licença e estará sujeita às medidas legais cabíveis.
