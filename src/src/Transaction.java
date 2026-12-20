import java.util.UUID;

public record Transaction(UUID txId, int fromId, int toId, long amount, Status status) {
    public static Transaction of(int fromId, int toId, long amount, Status status) {
        return new Transaction(UUID.randomUUID(), fromId, toId, amount, status);
    }
}