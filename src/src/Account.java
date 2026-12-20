import java.util.concurrent.locks.ReentrantLock;

public final class Account {
    private final int id;
    private long balance;
    private final ReentrantLock lock = new ReentrantLock();

    private Account(int id, long balance) {
        this.id = id;
        this.balance = balance;
    }

    public static Account create(int id, long balance) {
        if (balance < 0) {
            throw new IllegalArgumentException("Initial balance for account %d cannot be negative: %d".formatted(id, balance));
        }
        return new Account(id, balance);
    }

    public void withdraw(long amount) {
        if (amount <= 0 || this.balance < amount) {
            throw new IllegalArgumentException("Invalid withdraw amount %d for account %d (balance: %d)".formatted(amount, this.id, this.balance));
        }
        this.balance -= amount;
    }

    public void deposit(long amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("Deposit amount for account %d must be positive: %d".formatted(this.id, amount));
        }
        this.balance = Math.addExact(this.balance, amount);
    }

    public int getId() {
        return id;
    }

    public long getBalance() {
        return balance;
    }

    public ReentrantLock getLock() {
        return lock;
    }
}
