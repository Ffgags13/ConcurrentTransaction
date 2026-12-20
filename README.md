# Concurrent Transaction Ledger (Java)

Учебный проект, моделирующий высоконагруженный многопоточный реестр счетов и переводов (по мотивам архитектуры Parallel EVM / ERC-20). Программа демонстрирует безопасную работу с общими ресурсами в многопоточной среде без гонок данных и взаимных блокировок (Deadlock).

## Ключевые механизмы многопоточности

* **Гранулярные блокировки (Fine-Grained Locking):** Каждый счет (`Account`) защищен собственным экземпляром `ReentrantLock`. Независимые переводы между разными парами счетов выполняются параллельно.
* **Защита от Deadlock:** При переводе блокировки двух счетов всегда захватываются в строгом порядке возрастания их `id` (`fromId < toId`), что исключает взаимную блокировку при встречных переводах (`A -> B` и `B -> A`).
* **Атомарность и откат (Rollback):** Изменение балансов происходит только после успешного захвата обоих замков и проверки условий. При возникновении исключения во время зачисления средств списанная сумма возвращается отправителю.
* **Потокобезопасные коллекции:**
  * `ConcurrentHashMap` — для неблокирующего поиска и атомарной регистрации/удаления счетов.
  * `ConcurrentLinkedQueue` — для неблокирующей записи событий транзакций (`Transaction`) в общий журнал.
* **Оркестрация стресс-теста:** Пул потоков `ExecutorService` (`FixedThreadPool`) в связке с двумя синхронизаторами `CountDownLatch` (стартовый барьер для одновременного запуска потоков и финишный барьер для ожидания завершения всех задач).

## Структура проекта

* `Account` — потокобезопасная сущность счета с индивидуальным замком `ReentrantLock`.
* `AccountRegistry` — центральный реестр счетов, движок переводов и журнал транзакций.
* `Transaction` — неизменяемый `record`, фиксирующий результат операции.
* `Status` — перечисление статусов транзакции (`SUCCESS`, `REJECTED`, `FAILED`).
* `Main` — консольное меню для настройки параметров симуляции, проверки инварианта общей суммы и просмотра логов.


## Проверка корректности

После завершения каждого теста система проверяет главный финансовый инвариант: **сумма балансов всех счетов после тысяч параллельных переводов должна строго совпадать с начальной суммой в реестре**, а ни один счет не должен уйти в отрицательный баланс.


## Диаграмма последовательности (Sequence Diagram)

```mermaid
sequenceDiagram
    autonumber
    actor Main as Main Thread
    participant Start as startLatch (1)
    participant Done as doneLatch (N)
    participant Worker as Worker Thread (Pool)
    participant Registry as AccountRegistry
    participant Lock1 as Account (min ID)
    participant Lock2 as Account (max ID)
    participant Log as ConcurrentLinkedQueue

    Main->>Registry: createAccount(1..M, initialBalance)
    loop N задач
        Main->>Worker: executor.submit(task)
        Worker->>Start: await() (ожидание старта)
    end

    Main->>Start: countDown() (общий старт!)
    Main->>Done: await() (ожидание финиша)

    activate Worker
    Start-->>Worker: запуск исполнения
    Worker->>Registry: transfer(fromId, toId, amount)
    activate Registry

    Registry->>Lock1: lock.lock() (меньший ID)
    activate Lock1
    Registry->>Lock2: lock.lock() (больший ID)
    activate Lock2

    alt Баланс достаточен
        Registry->>Lock1: withdraw(amount)
        Registry->>Lock2: deposit(amount)
        Registry->>Log: add(Transaction[SUCCESS])
    else Недостаточно средств или неверный ID
        Registry->>Log: add(Transaction[REJECTED])
    end

    Registry->>Lock2: lock.unlock()
    deactivate Lock2
    Registry->>Lock1: lock.unlock()
    deactivate Lock1

    Registry-->>Worker: результат (true/false)
    deactivate Registry

    Worker->>Done: countDown() (в блоке finally)
    deactivate Worker

    Done-->>Main: все N задач завершены
    Main->>Registry: getTotalBalance() (проверка инварианта)
```
