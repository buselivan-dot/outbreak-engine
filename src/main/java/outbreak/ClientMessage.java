package outbreak;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * Everything the browser can ask for. "type" in the JSON says which one it is:
 * {"type":"use","tool":"POLICE","x":4500,"y":3500}
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = ClientMessage.Use.class, name = "use"),
    @JsonSubTypes.Type(value = ClientMessage.Speed.class, name = "speed"),
    @JsonSubTypes.Type(value = ClientMessage.NewGame.class, name = "new")
})
public sealed interface ClientMessage {
    record Use(Tool tool, double x, double y) implements ClientMessage {}

    record Speed(int index) implements ClientMessage {}

    record NewGame(Difficulty difficulty) implements ClientMessage {}
}
