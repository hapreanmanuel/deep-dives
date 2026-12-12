package ticketday.picks.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** A number from 0000 to 9999 that a player bought for a draw of the pick-your-number game. */
@Entity
@Table(name = "picked_number")
public class PickedNumber {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "picked_number_id")
    private Long id;

    @Column(name = "draw_id", nullable = false)
    private long drawId;

    @Column(name = "lucky_number", nullable = false)
    private int luckyNumber;

    @Column(name = "player_id", nullable = false)
    private long playerId;

    @Column(name = "picked_at", nullable = false)
    private LocalDateTime pickedAt;

    protected PickedNumber() {
    }

    public PickedNumber(long drawId, int luckyNumber, long playerId, LocalDateTime pickedAt) {
        this.drawId = drawId;
        this.luckyNumber = luckyNumber;
        this.playerId = playerId;
        this.pickedAt = pickedAt;
    }

    public Long getId() {
        return id;
    }

    public long getDrawId() {
        return drawId;
    }

    public int getLuckyNumber() {
        return luckyNumber;
    }

    public long getPlayerId() {
        return playerId;
    }

    public LocalDateTime getPickedAt() {
        return pickedAt;
    }
}
