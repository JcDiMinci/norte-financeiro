# Testes Manuais — Norte Financeiro (Aba Crédito)

> **Status geral:** Parcialmente validado no emulador (`emulator-5554`, `adb -e`) em 31/12/2026. Itens com `[x]` foram verificados integralmente; itens `[ ]` ainda têm subcasos pendentes.

---

## Fase 2A — Navegação, Identidade de Bancos, Resumo e Gestão de Cartões

- [x] **Bottom bar (5 abas) em `360dp` e fonte do sistema `1.3x`:** confirmar que `Início | Extrato/Lançamentos | Crédito | Metas | Relatórios` cabem em 1 linha sem corte/sobreposição e que `Metas` e `Relatórios` abrem as telas corretas.
- [x] **Estado vazio (0 cartões ativos):** na aba `Crédito`, confirmar o card `"Nenhum cartão cadastrado"` com o botão `"Cadastrar primeiro cartão"`, e que tocar no FAB `+ Lançar` abre o cadastro de cartão.
- [ ] **Cadastro com presets e `CUSTOM`:** criar um cartão `Nubank` (verificar preenchimento automático do nome, prévia ao vivo, bandeira e últimos 4 dígitos), um cartão escuro (`C6 Bank` ou `XP`) e um `Personalizado` (cor + iniciais).
- [x] **Tema Claro e Escuro (e temas extras Fishmans, Lark's Tongues, Beatrice):** confirmar borda claramente visível nos cartões escuros (`C6`, `XP`, `BTG`, `Sicoob`) e nos respectivos `BankIconBadge`.
- [ ] **FAB contextual e chips `"Qual cartão?"`:** na aba `Crédito`, selecionar um cartão específico e tocar em `+ Lançar` → deve abrir em **Despesa → Crédito** com ele selecionado e `BankIconBadge` nos chips. Voltar em `Todos` e tocar em `+ Lançar` → deve pré-selecionar o último cartão usado.
- [x] **Saldos ocultos (`ocultarSaldos`):** ativar o olho no topo e validar que o resumo da aba `Crédito`, o carrossel e a barra de limite mascaram valores com `R$ ••••`.
- [ ] **Comprometimento da renda:** validar que a faixa mostra percentual + texto (`Saudável` / `Atenção` / `Crítico`), com alerta `"Limite não é renda extra"` em `WARNING`/`CRITICAL` (a cor nunca é o único sinal).
- [ ] **Arquivar, restaurar e excluir:** tentar arquivar um cartão com lançamento pendente (deve bloquear explicando o motivo); criar cartão sem vínculos, arquivar, conferir em `"Cartões arquivados"` e restaurar. Confirmar bloqueio de exclusão quando houver vínculo.
- [x] **Aviso institucional em Ajustes:** conferir em `Ajustes → Sistema` abaixo da versão o aviso de que o app não tem vínculo com as instituições citadas.
- [ ] **Subaba legada (2A):** confirmar que `Lançamentos → Crédito` ainda está acessível pelo botão `"Abrir fatura em Lançamentos"` antes da 2B.

---

## Fase 2B — Painel da Fatura, Operações, Projeção, Parcelamentos e Remoção da Subaba

- [x] **Remoção da subaba `Crédito` em `Lançamentos`:** confirmar que `Lançamentos` agora tem 4 abas (`Fixas | Diárias | Receitas | Todos`), exibe atalho `"Abrir Crédito"`, e que compras no crédito continuam visíveis e pesquisáveis em `Diárias` e `Todos` (e fixas no crédito em `Fixas` e `Todos`).
- [ ] **Painel da fatura e filtros:** alternar `Todos | À vista | Parceladas | Estornos`, conferir resumo por categoria (com bolinha de cor, `%` e valor tabular) e toque para editar/excluir lançamento ou conta fixa da fatura.
- [ ] **Adiantar fatura aberta:** em fatura `Aberta`, tocar em `Adiantar`, validar bloqueio para valor > fatura, confirmar saída do saldo + abatimento sem fechar a fatura, e testar `Desfazer` no Snackbar.
- [ ] **Pagamento total e Reabrir:** pagar fatura total (confirmar diálogo mostrando valor e forma de pagamento), conferir status `Paga` e `Saldo realizado` atualizado; testar `Reabrir` (mostrando valor que volta ao saldo) e `Desfazer`.
- [ ] **Pagamento parcial e risco do rotativo:** em fatura `Fechada` ou `Vencida`, abrir `Parcial`, validar aviso destacado sobre rotativo, pagar parte com juros opcionais, confirmar `Saldo restante fatura MM/AA` na fatura seguinte e testar bloqueio de reabertura se a seguinte for paga.
- [ ] **Estorno:** registrar estorno na fatura, confirmar sinal `+`, redução da fatura e da categoria sem inflar receitas.
- [ ] **Projeção `6m | 12m` (Canvas + TalkBack):** alternar `6m` e `12m`, tocar em uma barra futura para abrir aquele mês, validar destaque de vencidas e ler a descrição acessível com TalkBack.
- [ ] **Parcelamentos ativos e antecipação:** validar progresso `x/y`, `Faltam Nx`, `Termina em Mmm/AA`, antecipar `Próximas` e `Últimas` (com e sem desconto), testar `Desfazer` e exclusão `"Só esta"` vs `"Esta e futuras"`.
- [ ] **Privacidade (`ocultarSaldos`):** confirmar que diálogos de pagamento/parcial/reabertura, lista da fatura, projeção `6m/12m` e parcelamentos mascaram valores com `R$ ••••`.
- [ ] **Temas extras (Editorial v2):** validar contraste dos diálogos, gráfico `6m/12m`, aviso de rotativo e botões em Claro, Escuro, Fishmans, Lark's Tongues e Beatrice.

---

## Fase 3 — Lembretes por Cartão, Cancelamento, Reagendamento e Auditoria

- [ ] **Lembrete individual por vencimento de cada cartão:** cadastrar dois cartões com vencimentos diferentes (um dentro da janela de antecedência com fatura > 0 e outro fora/pago) e confirmar que apenas o pendente próximo é avisado.
- [ ] **Cancelamento ao pagar fatura:** com uma notificação de vencimento ativa, pagar a última fatura pendente e confirmar que a notificação desaparece automaticamente.
- [ ] **Atualização ao pagar 1 de 2 cartões:** com dois cartões vencendo na janela, pagar um deles e confirmar que a notificação passa a listar apenas o que ainda está em aberto.
- [ ] **Reagendamento ao editar, arquivar, restaurar e reiniciar:** alterar o dia de vencimento de um cartão, arquivar/restaurar, restaurar um backup e reiniciar o aparelho; validar que o lembrete segue disparando no horário configurado com as datas atualizadas.
- [ ] **Privacidade nas notificações:** ativar `Ocultar saldos` e/ou `Bloqueio por biometria` e confirmar que a notificação ativa/nova oculta valores (`R$`), nomes de cartões e mantém texto genérico na tela de bloqueio (`VISIBILITY_PRIVATE`).

---

## Fase 4 — Experiência do Usuário (Prévia de Fatura, Simulador e Quinzena)

- [x] **"Vai cair em qual fatura?" no lançamento:** em **Despesa → Crédito**, conferir atualização ao vivo de fatura/vencimento (inclusive fim de semana → dia útil), nota de compra no dia do fechamento, mês ajustado manualmente, valor da parcela e limite livre restante após a compra.
- [ ] **Edição sem dupla contagem:** editar um lançamento de crédito existente (único e parcelado trocando de cartão com propagação às irmãs) e validar que o valor antigo é descontado antes de calcular limite livre e fatura de destino.
- [x] **Aviso de fatura fechada ou paga:** selecionar manualmente uma fatura já fechada ou paga no `LancamentoBottomSheet` (e simular uma data cuja 1ª fatura esteja fechada/paga no simulador) e confirmar o alerta visual claro.
- [ ] **Simulador "Posso parcelar?":** abrir pela aba `Crédito`, testar `1x` a `48x`, validar que nada é salvo, conferir impacto no limite (barra antes/depois), faixa do pior mês (`Saudável`/`Atenção`/`Crítico` + `"Limite não é renda extra"`), lista mês a mês e descrição TalkBack.
- [x] **Fatura por quinzena (soma de todos os cartões):** com 2 cartões vencendo na mesma quinzena, selecionar apenas 1 cartão e confirmar que a cobertura soma todas as faturas da quinzena e exibe `"Total de 2 faturas na Xª quinzena"`, sem descontar fatura ou fixa no crédito em dobro.
- [ ] **Reserva na quinzena anterior:** testar fatura descoberta com: (a) sobra total na anterior, (b) sobra parcial (deve sugerir apenas o que sobra e dizer quanto ainda falta), (c) anterior sem sobra (sem sugestão) e (d) anterior já encerrada (sem sugestão). Testar também `PAID`, `NO_INCOME` e modo `mensalUnico = true`.
- [ ] **Privacidade (`ocultarSaldos`):** ativar `Ocultar saldos` e validar que a prévia do lançamento, o simulador (incluindo TalkBack) e a fatura por quinzena mascaram valores (`R$ ••••`) e percentuais (`••%`), mantendo os avisos textuais.
- [ ] **Temas extras (Editorial v2):** validar contraste da prévia de fatura, do simulador e do card de cobertura por quinzena nos 6 temas (Sistema, Claro, Escuro, Fishmans, Lark's Tongues, Beatrice).

---

## Registro de validação pós-correção (31/12/2026 — `emulator-5554`)

- **Bug #6 (seletor único de mês):** PASSOU (`01_credito_unico_seletor.png`).
- **Bug #7 (separação categoria vs caixa previsto):** PASSOU (`Home Dez/26 = R$ 4.700,00`, `Home Fev/27 = −R$ 700,00 / Q1 R$ 1.800,00`, `Relatórios Alimentação = R$ 1.000,00`).
- **Cenário B (parcial R$ 500 em `Jan/27` + carryover + reabrir):** PASSOU (`Home Dez/26 = R$ 4.200,00`, `Home Jan/27 Saídas = R$ 0,00`, `Home Fev/27 = −R$ 1.200,00 / Q1 R$ 1.300,00`, chip `Saldo restante` íntegro no `FlowRow` em `09_b_fev_carryover_limpo.png`; reabrir voltou `Dez/26` para `R$ 4.700,00`).
- **Bugs #1/#2 (edição com adiantamento):** PASSOU (edição `R$ 1.000 → R$ 1.200` sem falso aviso de paga, `Limite livre após compra: R$ 2.100,00`).
- **Bug #3 (`Repetir rápido`):** PASSOU (exibe apenas `Compra A`, excluindo `Adiantamento`).
- **Bug #5 (simulador `6x R$ 200`):** PASSOU (resumo completo sem truncamento em `06_simulador_completo.png`).
- **Bug #8 (`360dp + 1.3x`, folga do FAB e tema `Beatrice`):** PASSOU (`Sem lançamentos` em 1 linha, `Extrato` na bottom bar em `10b_fim_lista_fab.png`, borboletas douradas suavizadas e nas margens em `11_beatrice_fix.png`).
