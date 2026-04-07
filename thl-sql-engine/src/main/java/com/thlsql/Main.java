package com.thlsql;

import com.thlsql.sql.QueryResult;
import com.thlsql.sql.ThlSqlEngine;
import com.thlsql.store.JsonlThlEventStore;
import net.sf.jsqlparser.JSQLParserException;

import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 用法: {@code java -cp ... com.thlsql.Main <thl.jsonl> "<SQL>"}
 * <p>示例 SQL: {@code SELECT seqno, schema_name, sql_text FROM thl WHERE source_id = 'db1' ORDER BY seqno DESC LIMIT 3}
 */
public final class Main {

    public static void main(String[] args) throws JSQLParserException {
        if (args.length < 2) {
            System.err.println("Usage: Main <path-to-thl.jsonl> \"SELECT ... FROM thl ...\"");
            System.exit(1);
        }
        Path path = Paths.get(args[0]);
        String sql = args[1];
        JsonlThlEventStore store = new JsonlThlEventStore(path);
        QueryResult r = new ThlSqlEngine().execute(sql, store);
        System.out.print(r.toString());
    }
}
