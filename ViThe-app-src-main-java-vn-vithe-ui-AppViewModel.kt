package vn.vithe.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import vn.vithe.ViTheApp
import vn.vithe.data.CardEntity
import vn.vithe.data.NotificationLogEntity
import vn.vithe.data.TransactionEntity
import vn.vithe.data.TxType
import vn.vithe.domain.Billing
import vn.vithe.domain.CardStatus
import java.time.LocalDate

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as ViTheApp).repository

    private fun <T> kotlinx.coroutines.flow.Flow<T>.state(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val cards = repo.cards.state(emptyList())
    val transactions = repo.transactions.state(emptyList())
    val logs = repo.logs.state(emptyList())

    /** Thẻ sắp đến hạn và còn nợ lên đầu. */
    val statuses: StateFlow<List<CardStatus>> = combine(repo.cards, repo.transactions) { cards, txs ->
        val today = LocalDate.now()
        cards.map { card -> Billing.status(card, txs.filter { it.cardId == card.id }, today) }
            .sortedWith(compareBy<CardStatus> { it.isPaid }.thenBy { it.dueDate })
    }.state(emptyList())

    val reviewCount = repo.transactions.map { list -> list.count { it.needsReview } }.state(0)

    fun saveCard(card: CardEntity) = viewModelScope.launch { repo.saveCard(card) }
    fun deleteCard(id: Long) = viewModelScope.launch { repo.deleteCard(id) }

    fun saveTx(tx: TransactionEntity) = viewModelScope.launch { repo.saveTx(tx) }
    fun deleteTx(id: Long) = viewModelScope.launch { repo.deleteTx(id) }

    fun recordPayment(cardId: Long, amount: Long) = saveTx(
        TransactionEntity(cardId = cardId, amount = amount, type = TxType.PAYMENT, merchant = "Thanh toán dư nợ thẻ")
    )

    fun createFromLog(log: NotificationLogEntity, onResult: (Boolean) -> Unit) = viewModelScope.launch {
        onResult(repo.createTxFromLog(log))
    }

    fun clearLogs() = viewModelScope.launch { repo.clearLogs() }
}
