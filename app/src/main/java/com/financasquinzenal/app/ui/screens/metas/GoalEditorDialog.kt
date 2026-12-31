package com.financasquinzenal.app.ui.screens.metas

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.GoalItem
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.components.CentsMaskedField
import com.financasquinzenal.app.ui.theme.FinanceTheme
import java.math.BigDecimal

@Composable
internal fun GoalEditorDialog(
    initialGoal: GoalItem,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (GoalItem) -> Unit,
    onSaveWithInitial: ((GoalItem, BigDecimal) -> Unit)? = null
) {
    val colors = FinanceTheme.colors
    var nome by rememberSaveable(initialGoal.id) { mutableStateOf(initialGoal.nome) }
    var metaCents by rememberSaveable(initialGoal.id) { mutableLongStateOf(MoneyUtil.toCents(initialGoal.metaValor)) }
    var initialSavedCents by rememberSaveable(initialGoal.id) { mutableLongStateOf(0L) }
    var isDivida by rememberSaveable(initialGoal.id) { mutableStateOf(initialGoal.isDivida) }
    var erroMsg by rememberSaveable(initialGoal.id) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.card,
        title = {
            Text(
                text = if (isNew) {
                    if (isDivida) "Novo acordo / dívida" else "Nova meta"
                } else {
                    if (isDivida) "Editar acordo / dívida" else "Editar meta"
                },
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nome,
                    onValueChange = {
                        nome = it
                        erroMsg = null
                    },
                    label = { Text("Nome da meta ou acordo") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                CentsMaskedField(
                    centsRaw = metaCents,
                    onCentsChange = {
                        metaCents = it
                        erroMsg = null
                    },
                    label = if (isDivida) "Total da dívida (R$)" else "Valor alvo (R$)"
                )
                if (isNew && onSaveWithInitial != null) {
                    CentsMaskedField(
                        centsRaw = initialSavedCents,
                        onCentsChange = {
                            initialSavedCents = it
                            erroMsg = null
                        },
                        label = if (isDivida) "Já pago (opcional)" else "Já guardado (opcional)"
                    )
                    Text(
                        text = "Opcional (deixe R$ 0,00 se estiver começando agora). Não desconta do saldo do mês atual.",
                        fontSize = 11.5.sp,
                        color = colors.textSecondary
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .toggleable(
                            value = isDivida,
                            role = Role.Switch,
                            onValueChange = { isDivida = it }
                        )
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Marcar como acordo / dívida",
                            fontSize = 13.sp,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Acompanha quitação de parcelas, sem opção de resgate.",
                            fontSize = 11.sp,
                            color = colors.textSecondary
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = isDivida, onCheckedChange = null)
                }
                if (erroMsg != null) {
                    Text(erroMsg!!, fontSize = 12.sp, color = colors.expense)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val nomeTrim = nome.trim()
                    val alvoBd = MoneyUtil.fromCents(metaCents)
                    val initialSavedBd = MoneyUtil.fromCents(initialSavedCents)
                    if (nomeTrim.isEmpty()) {
                        erroMsg = "Informe o nome da meta."
                        return@Button
                    }
                    if (alvoBd <= MoneyUtil.ZERO) {
                        erroMsg = "Informe um valor alvo maior que R$ 0,00."
                        return@Button
                    }
                    if (isNew && onSaveWithInitial != null && initialSavedBd > alvoBd) {
                        erroMsg = "O valor já ${if (isDivida) "pago" else "guardado"} não pode ser maior que o ${if (isDivida) "total da dívida" else "valor alvo"}."
                        return@Button
                    }
                    val updated = initialGoal.copy(
                        nome = nomeTrim,
                        metaValor = alvoBd,
                        isDivida = isDivida
                    )
                    if (isNew && onSaveWithInitial != null) {
                        onSaveWithInitial(updated, initialSavedBd)
                    } else {
                        onSave(updated)
                    }
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary)
            ) {
                Text("Salvar", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = colors.textSecondary)
            }
        }
    )
}
