package com.sqloptimizer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * SQL 优化结果
 */
public class OptimizationResult {

    private final String originalSql;
    private final String optimizedSql;
    private final boolean changed;
    private final List<String> rulesApplied;
    private final List<String> errors;

    public OptimizationResult(String originalSql, String optimizedSql, boolean changed,
                              List<String> rulesApplied, List<String> errors) {
        this.originalSql = originalSql;
        this.optimizedSql = optimizedSql;
        this.changed = changed;
        this.rulesApplied = rulesApplied != null ? new ArrayList<>(rulesApplied) : new ArrayList<>();
        this.errors = errors != null ? new ArrayList<>(errors) : new ArrayList<>();
    }

    public String getOriginalSql() {
        return originalSql;
    }

    public String getOptimizedSql() {
        return optimizedSql;
    }

    public boolean isChanged() {
        return changed;
    }

    public List<String> getRulesApplied() {
        return Collections.unmodifiableList(rulesApplied);
    }

    public List<String> getErrors() {
        return Collections.unmodifiableList(errors);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        if (changed) {
            sb.append("优化后 SQL:\n").append(optimizedSql).append("\n");
            if (!rulesApplied.isEmpty()) {
                sb.append("应用的规则: ").append(String.join(", ", rulesApplied)).append("\n");
            }
        } else {
            sb.append("未发生变化\n");
        }
        if (!errors.isEmpty()) {
            sb.append("警告/错误: ").append(String.join("; ", errors)).append("\n");
        }
        return sb.toString();
    }
}
