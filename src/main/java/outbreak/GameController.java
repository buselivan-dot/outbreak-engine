package outbreak;

import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Opening a game is one question with one answer, so it is a normal request. Playing it goes through GameSocket. */
@RestController
public class GameController {
    record NewRoom(Difficulty difficulty) {}

    record RoomCode(String code) {}

    private final Rooms rooms;

    public GameController(Rooms rooms) { this.rooms = rooms; }

    @PostMapping("/games")
    RoomCode open(@RequestBody NewRoom request) throws IOException {
        if (request.difficulty() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "difficulty is missing");
        Room room = rooms.open(request.difficulty())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "the server is full"));
        return new RoomCode(room.code());
    }
}
