package com.tuanji.bookkeeping.ui.screens

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign

@Composable
internal fun BillsTopBar(
    selectedLedgerName: String,
    year: Int,
    monthZeroBased: Int,
    currentYear: Int,
    isArchivedLedgerView: Boolean,
    showSearchBar: Boolean,
    searchKeyword: String,
    onOpenLedgerMenu: () -> Unit,
    onChangeMonth: (Int) -> Unit,
    onOpenCalendar: () -> Unit,
    onToggleSearch: () -> Unit,
    onAddManual: () -> Unit,
    ledgerMenu: @Composable () -> Unit
) {
    val design = LocalTuanJiDesign.current
    val shortMonthLabel = if (year == currentYear) "${monthZeroBased + 1}月" else "${year}年${monthZeroBased + 1}月"
    val month: @Composable () -> Unit = {

        if (!isArchivedLedgerView && !showSearchBar) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner))
                        .clickable(role = Role.Button) { onChangeMonth(-1) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = "上个月", modifier = Modifier.size(18.dp))
                }
                Text(
                    text = shortMonthLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner))
                        .clickable(role = Role.Button) { onChangeMonth(1) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = "下个月", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
    val actions: @Composable () -> Unit = {

        if (!showSearchBar) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner))
                    .clickable(role = Role.Button, onClick = onOpenCalendar),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = "记账日历", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner))
                .clickable(role = Role.Button, onClick = onToggleSearch),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (showSearchBar) Icons.Rounded.Close else Icons.Rounded.Search,
                contentDescription = if (showSearchBar) "关闭搜索" else "搜索账单",
                tint = if (showSearchBar || searchKeyword.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clickable(role = Role.Button, onClick = onAddManual),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(design.buttonCorner),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Add, contentDescription = "记一笔", modifier = Modifier.size(20.dp))
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val secondLine = !isArchivedLedgerView && !showSearchBar &&
            (maxWidth < 360.dp || LocalDensity.current.fontScale > 1.2f || year != currentYear)
        Column {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.weight(1f).widthIn(min = 88.dp)) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(design.chipCorner))
                            .clickable(role = Role.Button) { onOpenLedgerMenu() }
                            .padding(horizontal = 2.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = selectedLedgerName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f, fill = false),
                            overflow = TextOverflow.Ellipsis,
                            maxLines = 1
                        )
                        Icon(
                            Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "切换账本",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    ledgerMenu()
                }
                if (!secondLine) month()
                actions()
            }
            if (secondLine) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { month() }
        }
    }
}
