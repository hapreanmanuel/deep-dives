-- the pick-your-number game: a player buys a number from 0000 to 9999 for a draw, and each number
-- is sold once per draw
CREATE TABLE picked_number
(
    picked_number_id BIGINT      NOT NULL AUTO_INCREMENT,
    draw_id          BIGINT      NOT NULL,
    lucky_number     INT         NOT NULL,
    player_id        BIGINT      NOT NULL,
    picked_at        DATETIME(3) NOT NULL,
    PRIMARY KEY (picked_number_id),
    UNIQUE KEY uk_picked_number_draw_number (draw_id, lucky_number),
    CONSTRAINT fk_picked_number_draw FOREIGN KEY (draw_id) REFERENCES draw (draw_id),
    CONSTRAINT fk_picked_number_player FOREIGN KEY (player_id) REFERENCES player (player_id)
);
