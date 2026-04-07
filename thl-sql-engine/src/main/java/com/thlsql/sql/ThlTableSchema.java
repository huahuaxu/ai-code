package com.thlsql.sql;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** 虚拟表 {@code thl} 的列定义（与 {@link com.thlsql.model.ThlEvent#getColumn} 一致）。 */
public final class ThlTableSchema {

    public static final String TABLE_NAME = "thl";

    public static final List<String> COLUMN_NAMES = Collections.unmodifiableList(Arrays.asList(
            "seqno",
            "fragno",
            "last_frag",
            "epoch",
            "event_id",
            "source_id",
            "shard_id",
            "thl_file",
            "commit_time_ms",
            "event_type",
            "schema_name",
            "sql_text",
            "row_action",
            "table_name",
            "metadata_json"));

    private ThlTableSchema() {
    }
}
