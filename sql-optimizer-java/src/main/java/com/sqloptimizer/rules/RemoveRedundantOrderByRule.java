package com.sqloptimizer.rules;

import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.OrderByElement;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 移除 ORDER BY 中的冗余排序列
 * 例如: ORDER BY a, b, a  ->  ORDER BY a, b
 * 保留首次出现的列，移除后续重复
 */
public class RemoveRedundantOrderByRule implements RewriteRule {

    @Override
    public String getName() {
        return "RemoveRedundantOrderBy";
    }

    @Override
    public Statement apply(Statement statement) {
        if (!(statement instanceof Select)) {
            return statement;
        }
        Select select = (Select) statement;
        if (!(select.getSelectBody() instanceof PlainSelect)) {
            return statement;
        }
        PlainSelect plainSelect = (PlainSelect) select.getSelectBody();
        if (plainSelect.getOrderByElements() == null || plainSelect.getOrderByElements().isEmpty()) {
            return statement;
        }

        List<OrderByElement> elements = plainSelect.getOrderByElements();
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        List<OrderByElement> deduplicated = new ArrayList<>();

        for (OrderByElement elem : elements) {
            String key = elem.toString();
            if (!seen.contains(key)) {
                seen.add(key);
                deduplicated.add(elem);
            }
        }

        if (deduplicated.size() < elements.size()) {
            plainSelect.setOrderByElements(deduplicated);
        }

        return statement;
    }
}
