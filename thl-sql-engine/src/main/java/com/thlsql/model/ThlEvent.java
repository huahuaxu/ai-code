package com.thlsql.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * THL 事件在查询引擎中的逻辑视图，字段对齐 Continuent 文档中的展示项
 *（seqno、frag、epoch、event_id、source、schema、SQL/行变更摘要等）。
 * 真实磁盘 THL 为二进制 + 序列化 Java 对象；生产接入时可由导出工具或适配器填充本结构。
 */
public final class ThlEvent {

    private final long seqno;
    private final int fragno;
    private final boolean lastFrag;
    private final long epoch;
    private final String eventId;
    private final String sourceId;
    private final String shardId;
    private final String thlFile;
    /** 提交时间，毫秒时间戳（对应文档中 TIME 的语义，便于比较与排序） */
    private final Long commitTimeMs;
    private final String eventType;
    private final String schema;
    private final String sql;
    private final String rowAction;
    private final String tableName;
    private final Map<String, String> metadata;

    public ThlEvent(
            long seqno,
            int fragno,
            boolean lastFrag,
            long epoch,
            String eventId,
            String sourceId,
            String shardId,
            String thlFile,
            Long commitTimeMs,
            String eventType,
            String schema,
            String sql,
            String rowAction,
            String tableName,
            Map<String, String> metadata) {
        this.seqno = seqno;
        this.fragno = fragno;
        this.lastFrag = lastFrag;
        this.epoch = epoch;
        this.eventId = eventId;
        this.sourceId = sourceId;
        this.shardId = shardId;
        this.thlFile = thlFile;
        this.commitTimeMs = commitTimeMs;
        this.eventType = eventType;
        this.schema = schema;
        this.sql = sql;
        this.rowAction = rowAction;
        this.tableName = tableName;
        this.metadata = metadata != null
                ? Collections.unmodifiableMap(new LinkedHashMap<>(metadata))
                : Collections.emptyMap();
    }

    public long getSeqno() {
        return seqno;
    }

    public int getFragno() {
        return fragno;
    }

    public boolean isLastFrag() {
        return lastFrag;
    }

    public long getEpoch() {
        return epoch;
    }

    public String getEventId() {
        return eventId;
    }

    public String getSourceId() {
        return sourceId;
    }

    public String getShardId() {
        return shardId;
    }

    public String getThlFile() {
        return thlFile;
    }

    public Long getCommitTimeMs() {
        return commitTimeMs;
    }

    public String getEventType() {
        return eventType;
    }

    public String getSchema() {
        return schema;
    }

    public String getSql() {
        return sql;
    }

    public String getRowAction() {
        return rowAction;
    }

    public String getTableName() {
        return tableName;
    }

    public Map<String, String> getMetadata() {
        return metadata;
    }

    /**
     * SQL 虚拟表列名（小写蛇形，与文档 internal name 对应）。
     */
    public Object getColumn(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        switch (n) {
            case "seqno":
                return seqno;
            case "fragno":
                return fragno;
            case "last_frag":
            case "lastfrag":
                return lastFrag;
            case "epoch":
            case "epoch_number":
                return epoch;
            case "event_id":
                return eventId;
            case "source_id":
                return sourceId;
            case "shard_id":
                return shardId;
            case "thl_file":
                return thlFile;
            case "commit_time_ms":
                return commitTimeMs;
            case "event_type":
                return eventType;
            case "schema_name":
            case "schema":
                return schema;
            case "sql_text":
            case "sql":
                return sql;
            case "row_action":
                return rowAction;
            case "table_name":
                return tableName;
            case "metadata_json":
                return metadataJson();
            default:
                return null;
        }
    }

    public String metadataJson() {
        if (metadata.isEmpty()) {
            return "{}";
        }
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        boolean first = true;
        for (Map.Entry<String, String> e : metadata.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('"').append(escapeJson(e.getKey())).append("\":\"").append(escapeJson(e.getValue())).append('"');
        }
        sb.append('}');
        return sb.toString();
    }

    private static String escapeJson(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        ThlEvent thlEvent = (ThlEvent) o;
        return seqno == thlEvent.seqno
                && fragno == thlEvent.fragno
                && lastFrag == thlEvent.lastFrag
                && epoch == thlEvent.epoch
                && Objects.equals(eventId, thlEvent.eventId)
                && Objects.equals(sourceId, thlEvent.sourceId)
                && Objects.equals(shardId, thlEvent.shardId)
                && Objects.equals(thlFile, thlEvent.thlFile)
                && Objects.equals(commitTimeMs, thlEvent.commitTimeMs)
                && Objects.equals(eventType, thlEvent.eventType)
                && Objects.equals(schema, thlEvent.schema)
                && Objects.equals(sql, thlEvent.sql)
                && Objects.equals(rowAction, thlEvent.rowAction)
                && Objects.equals(tableName, thlEvent.tableName)
                && Objects.equals(metadata, thlEvent.metadata);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                seqno, fragno, lastFrag, epoch, eventId, sourceId, shardId, thlFile,
                commitTimeMs, eventType, schema, sql, rowAction, tableName, metadata);
    }
}
