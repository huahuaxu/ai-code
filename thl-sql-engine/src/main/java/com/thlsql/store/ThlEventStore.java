package com.thlsql.store;

import com.thlsql.model.ThlEvent;

import java.util.List;

/** 只读 THL 事件源，可由 JSONL、导出管道或日后 THL 二进制解析实现。 */
public interface ThlEventStore {
    List<ThlEvent> loadAll();
}
