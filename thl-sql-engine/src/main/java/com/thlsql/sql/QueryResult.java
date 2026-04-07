package com.thlsql.sql;

import java.util.Collections;
import java.util.List;
import java.util.Objects;

public final class QueryResult {

    private final List<String> columns;
    private final List<Object[]> rows;

    public QueryResult(List<String> columns, List<Object[]> rows) {
        this.columns = Collections.unmodifiableList(columns);
        this.rows = Collections.unmodifiableList(rows);
    }

    public List<String> getColumns() {
        return columns;
    }

    public List<Object[]> getRows() {
        return rows;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append(String.join("\t", columns)).append('\n');
        for (Object[] r : rows) {
            for (int i = 0; i < r.length; i++) {
                if (i > 0) {
                    sb.append('\t');
                }
                sb.append(r[i] == null ? "" : Objects.toString(r[i], ""));
            }
            sb.append('\n');
        }
        return sb.toString();
    }
}
