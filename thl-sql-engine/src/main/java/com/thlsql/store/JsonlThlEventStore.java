package com.thlsql.store;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;
import com.thlsql.model.ThlEvent;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 每行一个 JSON 对象，对应一条已展开的 THL 逻辑记录（便于与 `thl list` / 自定义导出对接）。
 */
public final class JsonlThlEventStore implements ThlEventStore {

    private final Path path;

    public JsonlThlEventStore(Path path) {
        this.path = path;
    }

    @Override
    public List<ThlEvent> loadAll() {
        List<ThlEvent> out = new ArrayList<>();
        try (BufferedReader br = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            int lineNo = 0;
            while ((line = br.readLine()) != null) {
                lineNo++;
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                try {
                    JsonObject o = JsonParser.parseString(line).getAsJsonObject();
                    out.add(fromJson(o));
                } catch (JsonParseException | IllegalStateException e) {
                    throw new IllegalStateException("Invalid JSON at " + path + ":" + lineNo, e);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read " + path, e);
        }
        return out;
    }

    private static ThlEvent fromJson(JsonObject o) {
        if (!o.has("seqno") || o.get("seqno").isJsonNull()) {
            throw new IllegalArgumentException("Missing required field: seqno");
        }
        long seqno = o.get("seqno").getAsLong();
        int fragno = o.has("fragno") && !o.get("fragno").isJsonNull() ? o.get("fragno").getAsInt() : 0;
        boolean lastFrag = !o.has("lastFrag") || o.get("lastFrag").isJsonNull() || o.get("lastFrag").getAsBoolean();
        long epoch = o.has("epoch") && !o.get("epoch").isJsonNull() ? o.get("epoch").getAsLong() : 0L;
        String eventId = str(o, "eventId");
        String sourceId = str(o, "sourceId");
        String shardId = str(o, "shardId");
        String thlFile = str(o, "thlFile");
        Long commitTimeMs = o.has("commitTimeMs") && !o.get("commitTimeMs").isJsonNull()
                ? o.get("commitTimeMs").getAsLong()
                : null;
        String eventType = str(o, "eventType");
        String schema = str(o, "schema");
        String sql = str(o, "sql");
        String rowAction = str(o, "rowAction");
        String tableName = str(o, "tableName");
        Map<String, String> meta = new LinkedHashMap<>();
        if (o.has("metadata") && o.get("metadata").isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("metadata").entrySet()) {
                JsonElement v = e.getValue();
                if (v != null && v.isJsonPrimitive()) {
                    meta.put(e.getKey().toLowerCase(Locale.ROOT), v.getAsString());
                }
            }
        }
        return new ThlEvent(
                seqno, fragno, lastFrag, epoch, eventId, sourceId, shardId, thlFile,
                commitTimeMs, eventType, schema, sql, rowAction, tableName, meta);
    }

    private static String str(JsonObject o, String key) {
        if (!o.has(key) || o.get(key).isJsonNull()) {
            return null;
        }
        return o.get(key).getAsString();
    }
}
