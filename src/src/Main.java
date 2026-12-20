import java.util.List;
import java.util.Scanner;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;

public class Main {
    private static AccountRegistry registry = new AccountRegistry();
    private static int currentAccountsCount = 0;

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);
        boolean running = true;

        while (running) {
            System.out.println("\n=== СИМУЛЯТОР МНОГОПОТОЧНЫХ ПЕРЕВОДОВ ===");
            System.out.println("1. Запустить новый стресс-тест (с настройкой параметров)");
            System.out.println("2. Показать последние N записей из лога транзакций");
            System.out.println("3. Показать лог с фильтром по статусу (SUCCESS / REJECTED / FAILED)");
            System.out.println("4. Показать текущие балансы первых 10 счетов");
            System.out.println("0. Выход");
            System.out.print("Выберите действие: ");

            String choice = scanner.nextLine().trim();

            switch (choice) {
                case "1" -> runStressTest(scanner);
                case "2" -> showRecentLogs(scanner);
                case "3" -> showFilteredLogs(scanner);
                case "4" -> showSampleAccounts();
                case "0" -> {
                    running = false;
                    System.out.println("Завершение работы.");
                }
                default -> System.out.println("Неверный ввод. Попробуйте снова.");
            }
        }
    }

    private static void runStressTest(Scanner scanner) {
        int accountsCount = readPositiveInt(scanner, "Количество счетов (например, 100): ", 2);
        long initialBalance = readPositiveLong(scanner, "Начальный баланс каждого счета (например, 1000): ", 1);
        int threadsCount = readPositiveInt(scanner, "Количество рабочих потоков (например, 20): ", 1);
        int transactionsCount = readPositiveInt(scanner, "Количество переводов (например, 10000): ", 1);

        // Создаем чистый реестр под новый тест
        registry = new AccountRegistry();
        currentAccountsCount = accountsCount;

        for (int i = 1; i <= accountsCount; i++) {
            registry.createAccount(i, initialBalance);
        }

        long expectedTotal = registry.getTotalBalance();
        System.out.println("\n--- Запуск теста ---");
        System.out.println("Начальный общий баланс: " + expectedTotal);

        ExecutorService executor = Executors.newFixedThreadPool(threadsCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(transactionsCount);

        long maxTransferAmount = Math.max(2, initialBalance / 2);

        for (int i = 0; i < transactionsCount; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    int fromId = ThreadLocalRandom.current().nextInt(1, accountsCount + 1);
                    int toId = ThreadLocalRandom.current().nextInt(1, accountsCount + 1);
                    long amount = ThreadLocalRandom.current().nextLong(1, maxTransferAmount);

                    registry.transfer(fromId, toId, amount);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        long startTime = System.currentTimeMillis();
        startLatch.countDown();

        try {
            doneLatch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.out.println("Тест был прерван.");
        } finally {
            executor.shutdown();
        }

        long duration = System.currentTimeMillis() - startTime;
        long actualTotal = registry.getTotalBalance();

        long successCount = registry.getTransactionLog().stream()
                .filter(tx -> tx.status() == Status.SUCCESS)
                .count();
        long rejectedCount = registry.getTransactionLog().stream()
                .filter(tx -> tx.status() == Status.REJECTED)
                .count();
        long failedCount = registry.getTransactionLog().stream()
                .filter(tx -> tx.status() == Status.FAILED)
                .count();

        System.out.println("\n--- Результаты теста ---");
        System.out.println("Время выполнения:       " + duration + " мс");
        System.out.println("Конечный общий баланс:  " + actualTotal);
        System.out.println("Всего записей в логе:   " + registry.getTransactionLog().size());
        System.out.println("  -> SUCCESS:           " + successCount);
        System.out.println("  -> REJECTED:          " + rejectedCount);
        System.out.println("  -> FAILED:            " + failedCount);
        System.out.println("Инвариант сохранен:     " + (expectedTotal == actualTotal ? "ДА (OK)" : "НЕТ (ОШИБКА!)"));
    }

    private static void showRecentLogs(Scanner scanner) {
        if (registry.getTransactionLog().isEmpty()) {
            System.out.println("Журнал транзакций пуст. Сначала запустите тест.");
            return;
        }

        int limit = readPositiveInt(scanner, "Сколько последних записей вывести? ", 1);
        List<Transaction> allLogs = List.copyOf(registry.getTransactionLog());
        int fromIndex = Math.max(0, allLogs.size() - limit);

        System.out.println("\n--- Последние " + (allLogs.size() - fromIndex) + " транзакций ---");
        for (int i = fromIndex; i < allLogs.size(); i++) {
            printTransaction(allLogs.get(i));
        }
    }

    private static void showFilteredLogs(Scanner scanner) {
        if (registry.getTransactionLog().isEmpty()) {
            System.out.println("Журнал транзакций пуст. Сначала запустите тест.");
            return;
        }

        System.out.print("Введите статус (SUCCESS, REJECTED или FAILED): ");
        String input = scanner.nextLine().trim().toUpperCase();

        Status targetStatus;
        try {
            targetStatus = Status.valueOf(input);
        } catch (IllegalArgumentException e) {
            System.out.println("Неизвестный статус.");
            return;
        }

        int limit = readPositiveInt(scanner, "Максимум записей для вывода (например, 20): ", 1);

        System.out.println("\n--- Транзакции со статусом " + targetStatus + " ---");
        registry.getTransactionLog().stream()
                .filter(tx -> tx.status() == targetStatus)
                .limit(limit)
                .forEach(Main::printTransaction);
    }

    private static void showSampleAccounts() {
        if (currentAccountsCount == 0) {
            System.out.println("Счета еще не созданы. Сначала запустите тест.");
            return;
        }

        int limit = Math.min(10, currentAccountsCount);
        System.out.println("\n--- Балансы счетов (первые " + limit + ") ---");
        for (int i = 1; i <= limit; i++) {
            Account acc = registry.getAccount(i);
            if (acc != null) {
                System.out.printf("Счет #%d: %d у.е.%n", acc.getId(), acc.getBalance());
            }
        }
    }

    private static void printTransaction(Transaction tx) {
        System.out.printf("[%s] ID: %s | %d -> %d | Сумма: %d%n",
                tx.status(), tx.txId(), tx.fromId(), tx.toId(), tx.amount());
    }

    private static int readPositiveInt(Scanner scanner, String prompt, int min) {
        while (true) {
            System.out.print(prompt);
            try {
                int value = Integer.parseInt(scanner.nextLine().trim());
                if (value >= min) return value;
                System.out.println("Число должно быть не меньше " + min);
            } catch (NumberFormatException e) {
                System.out.println("Введите корректное целое число.");
            }
        }
    }

    private static long readPositiveLong(Scanner scanner, String prompt, long min) {
        while (true) {
            System.out.print(prompt);
            try {
                long value = Long.parseLong(scanner.nextLine().trim());
                if (value >= min) return value;
                System.out.println("Число должно быть не меньше " + min);
            } catch (NumberFormatException e) {
                System.out.println("Введите корректное целое число.");
            }
        }
    }
}
