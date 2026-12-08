package io.github.luanfrombrazil.secondbrain.property;

import io.github.luanfrombrazil.secondbrain.flashcard.Cloze;
import io.github.luanfrombrazil.secondbrain.flashcard.Mode;
import io.github.luanfrombrazil.secondbrain.flashcard.Phase;
import io.github.luanfrombrazil.secondbrain.flashcard.ReviewItem;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The flashcard of a card (2.3.3): its mode, its texts and, for each question it makes, where it
 * is in the spaced repetition. Kept in the card's file, never in the note (D-28).
 */
public final class FlashcardProperty implements Property {

    public static final String KIND = "flashcard";

    /** A covered area of the picture, in fractions of its width and height. */
    public record Area(double x, double y, double width, double height) {
    }

    private Mode mode = Mode.BASIC;
    private String front = "";
    private String back = "";
    private String cloze = "";
    private String image;
    private final List<Area> areas = new ArrayList<>();
    private final Map<String, ReviewItem> items = new LinkedHashMap<>();

    public Mode mode() {
        return mode;
    }

    public void setMode(Mode mode) {
        this.mode = mode == null ? Mode.BASIC : mode;
    }

    /** The front, or empty for the card's title. */
    public String front() {
        return front;
    }

    public void setFront(String front) {
        this.front = front == null ? "" : front;
    }

    /** The back, or empty for the card's note. */
    public String back() {
        return back;
    }

    public void setBack(String back) {
        this.back = back == null ? "" : back;
    }

    public String cloze() {
        return cloze;
    }

    public void setCloze(String cloze) {
        this.cloze = cloze == null ? "" : cloze;
    }

    /** The picture of the occlusion, as the path of a file of the vault, or null. */
    public String image() {
        return image;
    }

    public void setImage(String image) {
        this.image = image;
    }

    public List<Area> areas() {
        return areas;
    }

    /** The questions the mode makes: the front, both ways, each gap of the cloze or each area. */
    public List<String> keys() {
        return switch (mode) {
            case BASIC, TYPE_ANSWER -> List.of("front");
            case BOTH_WAYS -> List.of("front", "back");
            case CLOZE -> Cloze.numbers(cloze).stream().map(n -> "c" + n).toList();
            case IMAGE_OCCLUSION -> {
                List<String> keys = new ArrayList<>();
                for (int i = 0; i < areas.size(); i++) {
                    keys.add("a" + i);
                }
                yield keys;
            }
        };
    }

    /** The item of a question; a question never answered is new. */
    public ReviewItem item(String key) {
        return items.getOrDefault(key, ReviewItem.fresh(key));
    }

    public void setItem(ReviewItem item) {
        items.put(item.key(), item);
    }

    /** The items of the questions the mode makes now, in order. */
    public List<ReviewItem> reviewItems() {
        return keys().stream().map(this::item).toList();
    }

    /** The item asked first: the earliest due, a new one counting as due now. */
    public ReviewItem first(Instant now) {
        return reviewItems().stream()
                .min(Comparator.comparing((ReviewItem item) -> item.due() == null ? now : item.due()))
                .orElse(null);
    }

    @SuppressWarnings("unchecked")
    static FlashcardProperty fromData(Map<String, Object> data) {
        FlashcardProperty property = new FlashcardProperty();
        property.mode = Mode.fromKey(data.get("mode"));
        property.front = text(data.get("front"));
        property.back = text(data.get("back"));
        property.cloze = text(data.get("cloze"));
        property.image = data.get("image") == null ? null : data.get("image").toString();
        if (data.get("areas") instanceof List<?> list) {
            for (Object entry : list) {
                if (entry instanceof Map<?, ?> area) {
                    property.areas.add(new Area(number(area.get("x")), number(area.get("y")), number(area.get("w")),
                            number(area.get("h"))));
                }
            }
        }
        if (data.get("items") instanceof Map<?, ?> found) {
            found.forEach((key, value) -> {
                if (key != null && value instanceof Map<?, ?> item) {
                    Map<String, Object> i = (Map<String, Object>) item;
                    property.items.put(key.toString(), new ReviewItem(key.toString(), Phase.fromKey(i.get("phase")),
                            instant(i.get("due")), number(i.get("interval")), (int) number(i.get("step")),
                            i.get("ease") == null ? ReviewItem.START_EASE : number(i.get("ease")),
                            number(i.get("stability")), number(i.get("difficulty")), (int) number(i.get("reviews")),
                            (int) number(i.get("lapses")), day(i.get("buried")), instant(i.get("last"))));
                }
            });
        }
        return property;
    }

    private static String text(Object value) {
        return value == null ? "" : value.toString();
    }

    private static double number(Object value) {
        return value instanceof Number n ? n.doubleValue() : 0;
    }

    private static Instant instant(Object value) {
        try {
            return value == null ? null : Instant.parse(value.toString());
        } catch (java.time.format.DateTimeParseException e) {
            return null;
        }
    }

    private static LocalDate day(Object value) {
        try {
            return value == null ? null : LocalDate.parse(value.toString());
        } catch (java.time.format.DateTimeParseException e) {
            return null;
        }
    }

    @Override
    public String kind() {
        return KIND;
    }

    @Override
    public Map<String, Object> toData() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("mode", mode.key());
        put(data, "front", front);
        put(data, "back", back);
        put(data, "cloze", cloze);
        if (image != null) {
            data.put("image", image);
        }
        if (!areas.isEmpty()) {
            List<Map<String, Object>> list = new ArrayList<>();
            for (Area area : areas) {
                Map<String, Object> a = new LinkedHashMap<>();
                a.put("x", area.x());
                a.put("y", area.y());
                a.put("w", area.width());
                a.put("h", area.height());
                list.add(a);
            }
            data.put("areas", list);
        }
        Map<String, Object> stored = new LinkedHashMap<>();
        for (ReviewItem item : items.values()) {
            if (item.phase() == Phase.NEW && item.buried() == null) {
                continue;
            }
            Map<String, Object> i = new LinkedHashMap<>();
            i.put("phase", item.phase().key());
            if (item.due() != null) {
                i.put("due", item.due().toString());
            }
            i.put("interval", item.interval());
            if (item.step() > 0) {
                i.put("step", item.step());
            }
            i.put("ease", item.ease());
            if (item.stability() > 0) {
                i.put("stability", item.stability());
                i.put("difficulty", item.difficulty());
            }
            i.put("reviews", item.reviews());
            i.put("lapses", item.lapses());
            if (item.buried() != null) {
                i.put("buried", item.buried().toString());
            }
            if (item.last() != null) {
                i.put("last", item.last().toString());
            }
            stored.put(item.key(), i);
        }
        if (!stored.isEmpty()) {
            data.put("items", stored);
        }
        return data;
    }

    private static void put(Map<String, Object> data, String key, String value) {
        if (value != null && !value.isEmpty()) {
            data.put(key, value);
        }
    }
}
