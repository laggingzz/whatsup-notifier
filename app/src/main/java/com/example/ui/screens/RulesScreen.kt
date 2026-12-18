package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.local.DiscoveredChatEntity
import com.example.data.local.WatchRuleEntity
import com.example.domain.AlertMode
import com.example.domain.MatchMode
import com.example.domain.RuleTargetType
import com.example.ui.MainUiState

private enum class RuleFilter(val label: String) {
  ALL("All"),
  CONTACTS("Contacts"),
  GROUPS("Groups"),
  ARMED("Active"),
}

@Composable
fun RulesScreen(
  state: MainUiState,
  onAddRules: (
    namesRaw: String,
    selectedDiscovered: Set<DiscoveredChatEntity>,
    targetType: RuleTargetType,
    matchMode: MatchMode,
    alertMode: AlertMode,
    readMessageBody: Boolean,
    repeatUntilDismissed: Boolean,
    keywordFilter: String,
    includeWhatsAppBusiness: Boolean,
  ) -> Unit,
  onUpdateRule: (WatchRuleEntity) -> Unit,
  onToggleRule: (Long, Boolean) -> Unit,
  onDeleteRule: (Long) -> Unit,
  onTestRule: (WatchRuleEntity) -> Unit,
  onScanWhatsApp: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedFilter by remember { mutableStateOf(RuleFilter.ALL) }
  var showSheet by remember { mutableStateOf(false) }
  var editingRule by remember { mutableStateOf<WatchRuleEntity?>(null) }

  val filteredRules =
    remember(state.rules, selectedFilter) {
      when (selectedFilter) {
        RuleFilter.ALL -> state.rules
        RuleFilter.CONTACTS -> state.rules.filter { it.targetType == RuleTargetType.CONTACT }
        RuleFilter.GROUPS -> state.rules.filter { it.targetType == RuleTargetType.GROUP }
        RuleFilter.ARMED -> state.rules.filter { it.isEnabled }
      }
    }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    floatingActionButton = {
      ExtendedFloatingActionButton(
        onClick = {
          editingRule = null
          showSheet = true
        },
        icon = { Icon(Icons.Default.Add, contentDescription = null) },
        text = { Text("Add Contacts / Groups") },
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier.testTag("fab_add_rule"),
      )
    },
  ) { innerPadding ->
    Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
      // Filter Chips Row
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        RuleFilter.entries.forEach { filter ->
          FilterChip(
            selected = selectedFilter == filter,
            onClick = { selectedFilter = filter },
            label = {
              val count =
                when (filter) {
                  RuleFilter.ALL -> state.rules.size
                  RuleFilter.CONTACTS ->
                    state.rules.count { it.targetType == RuleTargetType.CONTACT }
                  RuleFilter.GROUPS ->
                    state.rules.count { it.targetType == RuleTargetType.GROUP }
                  RuleFilter.ARMED -> state.rules.count { it.isEnabled }
                }
              Text("${filter.label} ($count)")
            },
            modifier = Modifier.testTag("filter_${filter.name.lowercase()}"),
          )
        }
      }

      if (filteredRules.isEmpty()) {
        Box(
          modifier = Modifier.fillMaxSize().padding(32.dp),
          contentAlignment = Alignment.Center,
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Box(
              modifier =
                Modifier.size(72.dp)
                  .clip(RoundedCornerShape(22.dp))
                  .background(MaterialTheme.colorScheme.primaryContainer),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Outlined.Forum,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(36.dp),
              )
            }
            Text(
              text = "No Priority Rules Yet",
              style = MaterialTheme.typography.titleLarge,
              textAlign = TextAlign.Center,
            )
            Text(
              text =
                "Tap \"Add Contacts / Groups\" to choose multiple WhatsApp contacts or group chats and decide whether they trigger an alarm, read aloud, or both.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
            )
          }
        }
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxSize(),
          contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          items(filteredRules, key = { it.id }) { rule ->
            RuleCard(
              rule = rule,
              onToggle = { enabled -> onToggleRule(rule.id, enabled) },
              onTest = { onTestRule(rule) },
              onEdit = {
                editingRule = rule
                showSheet = true
              },
              onDelete = { onDeleteRule(rule.id) },
            )
          }
        }
      }
    }
  }

  if (showSheet) {
    AddEditRuleSheet(
      existingRule = editingRule,
      discoveredChats = state.discoveredChats,
      lastScanMessage = state.lastScanMessage,
      defaultAlertMode = state.settings.defaultAlertMode,
      onScanWhatsApp = onScanWhatsApp,
      onDismiss = { showSheet = false },
      onSaveNew = {
        namesRaw,
        selectedDiscovered,
        targetType,
        matchMode,
        alertMode,
        readBody,
        repeat,
        keyword,
        includeBusiness ->
        onAddRules(
          namesRaw,
          selectedDiscovered,
          targetType,
          matchMode,
          alertMode,
          readBody,
          repeat,
          keyword,
          includeBusiness,
        )
        showSheet = false
      },
      onSaveEdit = { updated ->
        onUpdateRule(updated)
        showSheet = false
      },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleCard(
  rule: WatchRuleEntity,
  onToggle: (Boolean) -> Unit,
  onTest: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  Card(
    shape = RoundedCornerShape(18.dp),
    colors =
      CardDefaults.cardColors(
        containerColor =
          if (rule.isEnabled) MaterialTheme.colorScheme.surface
          else MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
      ),
    border =
      BorderStroke(
        1.dp,
        if (rule.isEnabled) MaterialTheme.colorScheme.outlineVariant
        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
      ),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Box(
          modifier =
            Modifier.size(44.dp)
              .clip(RoundedCornerShape(14.dp))
              .background(
                if (rule.targetType == RuleTargetType.GROUP)
                  MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.primaryContainer
              ),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector =
              if (rule.targetType == RuleTargetType.GROUP) Icons.Default.Groups
              else Icons.Default.Person,
            contentDescription = rule.targetType.label,
            tint =
              if (rule.targetType == RuleTargetType.GROUP)
                MaterialTheme.colorScheme.onSecondaryContainer
              else MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }

        Column(modifier = Modifier.weight(1f)) {
          Text(text = rule.displayName, style = MaterialTheme.typography.titleMedium)
          Text(
            text = "${rule.targetType.label} • ${rule.matchMode.label}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Switch(
          checked = rule.isEnabled,
          onCheckedChange = onToggle,
          modifier =
            Modifier.testTag("switch_rule_${rule.id}").semantics {
              contentDescription = "Enable alert rule for ${rule.displayName}"
            },
        )
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        RuleBadge(
          icon =
            if (rule.alertMode == AlertMode.ALARM_ONLY) Icons.Default.NotificationsActive
            else Icons.Default.RecordVoiceOver,
          text = rule.alertMode.label,
          containerColor = MaterialTheme.colorScheme.primaryContainer,
          contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        )

        if (rule.alertMode != AlertMode.ALARM_ONLY) {
          RuleBadge(
            text = if (rule.readMessageBody) "Reads Message" else "Sender Only",
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        if (rule.repeatUntilDismissed) {
          RuleBadge(
            text = "Until Turned Off",
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
          )
        }

        if (rule.keywordFilter.isNotBlank()) {
          RuleBadge(
            text = "Keywords: ${rule.keywordFilter}",
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onTest,
          modifier = Modifier.testTag("btn_test_rule_${rule.id}"),
        ) {
          Icon(
            imageVector = Icons.Default.PlayArrow,
            contentDescription = "Test alert for ${rule.displayName}",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
          )
        }
        IconButton(
          onClick = onEdit,
          modifier = Modifier.testTag("btn_edit_rule_${rule.id}"),
        ) {
          Icon(
            imageVector = Icons.Default.Edit,
            contentDescription = "Edit rule for ${rule.displayName}",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
          )
        }
        IconButton(
          onClick = onDelete,
          modifier = Modifier.testTag("btn_delete_rule_${rule.id}"),
        ) {
          Icon(
            imageVector = Icons.Default.DeleteOutline,
            contentDescription = "Delete rule for ${rule.displayName}",
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun RuleBadge(
  text: String,
  containerColor: androidx.compose.ui.graphics.Color,
  contentColor: androidx.compose.ui.graphics.Color,
  icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
  Surface(color = containerColor, shape = RoundedCornerShape(8.dp)) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      if (icon != null) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(14.dp))
      }
      Text(text = text, style = MaterialTheme.typography.labelSmall, color = contentColor)
    }
  }
}
