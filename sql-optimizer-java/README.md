# SQL 优化改写工具

基于 Java 和 JSqlParser 实现的 SQL 优化改写工具，支持多种可扩展的改写规则。

## 功能特性

### 条件简化
- **RemoveRedundantCondition**：`WHERE 1=1 AND a=b` → `WHERE a=b`
- **RemoveFalseCondition**：`WHERE 1=0` → 添加 `LIMIT 0`；`WHERE ... AND 1=0` → 永假
- **ConstantFolding**：`WHERE 1+1=2` → `WHERE 1=1`（恒真，可被移除）
- **SimplifyNotExpression**：`NOT(a = b)` → `a <> b`；`NOT(a > b)` → `a <= b`
- **RemoveRedundantParentheses**：`((a = 1))` → `a = 1`
- **ExpandBooleanComparison**：`a=1 AND a=1` → `a=1`

### IN/OR 优化
- **SimplifyInToEquals**：`col IN (1)` → `col = 1`（便于利用索引）
- **OrToIn**：`col = 1 OR col = 2 OR col = 3` → `col IN (1, 2, 3)`

### 范围优化
- **UseBetween**：`col >= 1 AND col <= 10` → `col BETWEEN 1 AND 10`

### 子查询优化
- **FlattenSimpleSubquery**：展平简单 FROM 子查询  
  例：`FROM (SELECT * FROM t) x` → `FROM t x`
- **InSubqueryToJoin**：将非相关 IN 子查询转换为 JOIN  
  例：`SELECT * FROM t1 WHERE t1.id IN (SELECT aid FROM t2)` → `SELECT t1.* FROM t1 INNER JOIN (SELECT DISTINCT aid FROM t2) _sub ON t1.id = _sub.aid`

### 等值传递
- **RemoveRedundantEquality**：基于等值传递移除冗余等值谓词  
  例：`a.id=b.aid AND b.aid=5 AND a.id=5` → `a.id=b.aid AND b.aid=5`
- **PushEqualityToJoin**：将 WHERE 中涉及 JOIN 列的等值常量下推到 JOIN ON  
  例：`FROM a JOIN b ON a.id=b.aid WHERE b.aid=5` → `FROM a JOIN b ON a.id=b.aid AND b.aid=5`

### 连接优化
- **OuterJoinToInnerJoin**：当 WHERE 对右表列有排斥 NULL 的条件时，LEFT/RIGHT JOIN → INNER JOIN  
  例：`FROM a LEFT JOIN b ON a.id=b.aid WHERE b.status=1` → `FROM a INNER JOIN b ON a.id=b.aid WHERE b.status=1`
- **RemoveUnusedJoin**：移除未使用的连接（去连接）  
  - LEFT JOIN：当右表列未被 SELECT/WHERE/ORDER BY/GROUP BY 引用时移除  
  - 冗余自连接：`A JOIN A a2 ON a.id=a2.id` 且仅使用 a 的列时简化为 A  
  注意：SELECT * 时不生效

### 其他
- **RemoveRedundantOrderBy**：`ORDER BY a, b, a` → `ORDER BY a, b`
- **FormatSql**：统一空白，便于阅读

## 环境要求

- JDK 11+
- Maven 3.6+

## 构建

```bash
mvn clean package
```

生成 `target/sql-optimizer-jar-with-dependencies.jar`，可直接运行。

## 使用方式

### 1. 命令行 - 直接传入 SQL

```bash
java -jar target/sql-optimizer-jar-with-dependencies.jar "SELECT * FROM users WHERE 1=1 AND id IN (1)"
```

### 2. 命令行 - 从文件读取

```bash
java -jar target/sql-optimizer-jar-with-dependencies.jar -f query.sql
```

### 3. 管道输入

```bash
echo "SELECT * FROM t WHERE 1=1 AND status IN (1)" | java -jar target/sql-optimizer-jar-with-dependencies.jar
```

### 4. API 调用

```java
import com.sqloptimizer.SQLOptimizer;
import com.sqloptimizer.OptimizationResult;

SQLOptimizer optimizer = new SQLOptimizer();
OptimizationResult result = optimizer.optimize("SELECT * FROM t WHERE 1=1 AND id IN (1)");

System.out.println(result.getOptimizedSql());
System.out.println("应用的规则: " + result.getRulesApplied());
```

## 自定义规则

实现 `RewriteRule` 接口并注册：

```java
public class MyRule implements RewriteRule {
    @Override
    public String getName() { return "MyRule"; }

    @Override
    public Statement apply(Statement statement) {
        // 改写逻辑
        return statement;
    }
}

List<RewriteRule> rules = Arrays.asList(
    new RemoveRedundantConditionRule(),
    new MyRule()
);
SQLOptimizer optimizer = new SQLOptimizer(rules, true);
```

## 项目结构

```
sql-optimizer-java/
├── pom.xml
├── README.md
└── src/main/java/com/sqloptimizer/
    ├── Main.java              # CLI 入口
    ├── SQLOptimizer.java      # 优化引擎
    ├── OptimizationResult.java# 结果封装
    └── rules/
        ├── RewriteRule.java              # 规则接口
        ├── RemoveRedundantConditionRule.java
        ├── RemoveFalseConditionRule.java
        ├── ConstantFoldingRule.java
        ├── SimplifyInToEqualsRule.java
        ├── OrToInRule.java
        ├── SimplifyNotExpressionRule.java
        ├── UseBetweenRule.java
        ├── RemoveRedundantParenthesesRule.java
        ├── ExpandBooleanComparisonRule.java
        ├── RemoveRedundantOrderByRule.java
        ├── FlattenSimpleSubqueryRule.java
        ├── InSubqueryToJoinRule.java
        ├── RemoveRedundantEqualityRule.java
        ├── PushEqualityToJoinRule.java
        ├── OuterJoinToInnerJoinRule.java
        ├── RemoveUnusedJoinRule.java
        ├── UseNotExistsRule.java
        └── FormatSqlRule.java
```

## 依赖

- [JSqlParser](https://github.com/JSQLParser/JSqlParser) 4.6：SQL 解析与 AST 操作

## 许可证

MIT
