import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

public class AccountRegistry {
    private final ConcurrentHashMap<Integer, Account> accounts = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<Transaction> transactionLog = new ConcurrentLinkedQueue<>();

    public void createAccount(int id, long initialBalance) {
        Account newAccount = Account.create(id, initialBalance);
        if (accounts.putIfAbsent(id, newAccount) != null) {
            throw new IllegalArgumentException("Account with id %d already exists".formatted(id));
        }
    }

    public Account getAccount(int id) {
        return accounts.get(id);
    }

    public boolean removeAccount(int id) {
        Account account = accounts.get(id);
        if (account == null) return false;

        account.getLock().lock();
        try {
            if (account.getBalance() > 0) {
                throw new IllegalStateException("Cannot remove account %d with non-zero balance: %d".formatted(id, account.getBalance()));
            }
            return accounts.remove(id, account);
        } finally {
            account.getLock().unlock();
        }
    }
    /**
     * Выполняет потокобезопасный перевод средств между двумя счетами.
     * <p>
     * Для предотвращения взаимных блокировок (Deadlock) при встречных переводах
     * блокировки {@link java.util.concurrent.locks.ReentrantLock} обоих счетов
     * захватываются в строгом порядке возрастания их идентификаторов.
     * <p>
     * Операция атомарна: при возникновении сбоя после списания средств со счета
     * отправителя выполняется автоматический откат (rollback) баланса.
     * Результат каждой попытки фиксируется в потокобезопасном журнале транзакций.
     *
     * @param fromId идентификатор счета отправителя
     * @param toId   идентификатор счета получателя
     * @param amount сумма перевода (должна быть строго положительной)
     * @return {@code true}, если перевод выполнен успешно ({@link Status#SUCCESS});
     *         {@code false}, если операция отклонена из-за некорректных параметров,
     *         отсутствия счета или нехватки средств ({@link Status#REJECTED})
     */
    public boolean transfer(int fromId, int toId, long amount) {
        if (amount <= 0 || fromId == toId) {
            transactionLog.add(Transaction.of(fromId, toId, amount, Status.REJECTED));
            return false;
        }

        Account from = accounts.get(fromId);
        Account to = accounts.get(toId);

        if (from == null || to == null) {
            transactionLog.add(Transaction.of(fromId, toId, amount, Status.REJECTED));
            return false;
        }

        // Упорядочивание замков по ID для защиты от Deadlock
        Account firstLock = fromId < toId ? from : to;
        Account secondLock = fromId < toId ? to : from;

        firstLock.getLock().lock();
        try {
            secondLock.getLock().lock();
            try {
                // Повторная проверка, что счета не удалили, пока ждали замок
                if (!accounts.containsKey(fromId) || !accounts.containsKey(toId)) {
                    transactionLog.add(Transaction.of(fromId, toId, amount, Status.REJECTED));
                    return false;
                }

                if (from.getBalance() < amount) {
                    transactionLog.add(Transaction.of(fromId, toId, amount, Status.REJECTED));
                    return false;
                }

                Transaction successTx = Transaction.of(fromId, toId, amount, Status.SUCCESS);
                from.withdraw(amount);
                try {
                    to.deposit(amount);
                    transactionLog.add(successTx);
                    return true;
                } catch (Throwable e) {
                    from.deposit(amount); // Откат при сбое
                    transactionLog.add(Transaction.of(fromId, toId, amount, Status.FAILED));
                    throw e;
                }
            } finally {
                secondLock.getLock().unlock();
            }
        } finally {
            firstLock.getLock().unlock();
        }
    }

    public long getTotalBalance() {
        return accounts.values().stream()
                .mapToLong(Account::getBalance)
                .sum();
    }

    public ConcurrentLinkedQueue<Transaction> getTransactionLog() {
        return transactionLog;
    }
}
