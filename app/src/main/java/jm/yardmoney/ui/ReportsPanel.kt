package jm.yardmoney.ui

import androidx.compose.runtime.*
import jm.yardmoney.AppModel
import jm.yardmoney.data.*

/** The Insights tab: every chart, comparison and note comes from [FinancialCharts]. */
@Composable
internal fun ReportsPanel(model: AppModel, data: FinanceSnapshot) {
    FinancialCharts(data, model.repo.today)
}
