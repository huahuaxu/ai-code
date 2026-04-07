"""
SQL 优化改写工具
支持多种优化规则的 SQL 解析、改写和格式化
"""

from .engine import SQLOptimizer, OptimizationResult
from .rules import ALL_RULES

__version__ = "1.0.0"
__all__ = ["SQLOptimizer", "OptimizationResult", "ALL_RULES"]
