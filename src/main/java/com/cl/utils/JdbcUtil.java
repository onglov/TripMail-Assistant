package com.cl.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * JDBC操作工具类
 * 基于JdbcTemplate实现数据库连接、查询等操作
 * 确保数据库操作的安全性和可维护性
 */
@Component
public class JdbcUtil {

    private static final Logger logger = LoggerFactory.getLogger(JdbcUtil.class);

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * 查询用户邮箱地址
     * 根据用户标识（用户名或用户ID）查询对应的邮箱地址
     *
     * @param userIdentifier 用户标识（用户名或用户ID）
     * @return 邮箱地址，如果未找到返回null
     */
    public String queryUserEmail(String userIdentifier) {
        try {
            logger.info("开始查询用户邮箱，用户标识: {}", userIdentifier);

            // 先尝试按用户名查询
            String sqlByUsername = "SELECT email FROM users WHERE username = ?";
            List<String> emails = jdbcTemplate.query(sqlByUsername, 
                (rs, rowNum) -> rs.getString("email"), 
                userIdentifier);

            if (!emails.isEmpty()) {
                logger.info("通过用户名查询到邮箱: {}", emails.get(0));
                return emails.get(0);
            }

            // 如果按用户名未找到，尝试按用户ID查询
            String sqlById = "SELECT email FROM users WHERE user_id = ?";
            emails = jdbcTemplate.query(sqlById, 
                (rs, rowNum) -> rs.getString("email"), 
                userIdentifier);

            if (!emails.isEmpty()) {
                logger.info("通过用户ID查询到邮箱: {}", emails.get(0));
                return emails.get(0);
            }

            logger.warn("未找到用户对应的邮箱，用户标识: {}", userIdentifier);
            return null;

        } catch (Exception e) {
            logger.error("查询用户邮箱失败，用户标识: {}，错误: {}", userIdentifier, e.getMessage(), e);
            return null;
        }
    }

    /**
     * 查询用户完整信息
     *
     * @param userIdentifier 用户标识
     * @return 用户信息Map，包含username, email, user_id等字段
     */
    public Map<String, Object> queryUserInfo(String userIdentifier) {
        try {
            logger.info("开始查询用户信息，用户标识: {}", userIdentifier);

            // 先尝试按用户名查询
            String sqlByUsername = "SELECT * FROM users WHERE username = ?";
            List<Map<String, Object>> users = jdbcTemplate.queryForList(sqlByUsername, userIdentifier);

            if (!users.isEmpty()) {
                logger.info("通过用户名查询到用户信息");
                return users.get(0);
            }

            // 如果按用户名未找到，尝试按用户ID查询
            String sqlById = "SELECT * FROM users WHERE user_id = ?";
            users = jdbcTemplate.queryForList(sqlById, userIdentifier);

            if (!users.isEmpty()) {
                logger.info("通过用户ID查询到用户信息");
                return users.get(0);
            }

            logger.warn("未找到用户信息，用户标识: {}", userIdentifier);
            return null;

        } catch (Exception e) {
            logger.error("查询用户信息失败，用户标识: {}，错误: {}", userIdentifier, e.getMessage(), e);
            return null;
        }
    }

    /**
     * 执行查询操作，返回列表
     *
     * @param sql SQL语句
     * @param rowMapper 行映射器
     * @param params 参数
     * @return 查询结果列表
     */
    public <T> List<T> queryList(String sql, RowMapper<T> rowMapper, Object... params) {
        try {
            logger.info("执行查询SQL: {}", sql);
            return jdbcTemplate.query(sql, rowMapper, params);
        } catch (Exception e) {
            logger.error("查询执行失败，SQL: {}，错误: {}", sql, e.getMessage(), e);
            return null;
        }
    }

    /**
     * 执行查询操作，返回单个对象
     *
     * @param sql SQL语句
     * @param rowMapper 行映射器
     * @param params 参数
     * @return 查询结果对象
     */
    public <T> T queryOne(String sql, RowMapper<T> rowMapper, Object... params) {
        try {
            logger.info("执行查询SQL: {}", sql);
            List<T> results = jdbcTemplate.query(sql, rowMapper, params);
            return results.isEmpty() ? null : results.get(0);
        } catch (Exception e) {
            logger.error("查询执行失败，SQL: {}，错误: {}", sql, e.getMessage(), e);
            return null;
        }
    }

    /**
     * 执行更新操作（INSERT/UPDATE/DELETE）
     *
     * @param sql SQL语句
     * @param params 参数
     * @return 受影响的行数
     */
    public int update(String sql, Object... params) {
        try {
            logger.info("执行更新SQL: {}", sql);
            int rows = jdbcTemplate.update(sql, params);
            logger.info("更新操作完成，受影响行数: {}", rows);
            return rows;
        } catch (Exception e) {
            logger.error("更新执行失败，SQL: {}，错误: {}", sql, e.getMessage(), e);
            return 0;
        }
    }

    /**
     * 检查用户是否存在
     *
     * @param userIdentifier 用户标识
     * @return true表示存在，false表示不存在
     */
    public boolean userExists(String userIdentifier) {
        try {
            // 同时按 username 和 user_id 查询，支持用户输入姓名或数字 ID 两种标识。
            String sql = "SELECT COUNT(*) FROM users WHERE username = ? OR user_id = ?";
            Integer count = jdbcTemplate.queryForObject(sql, Integer.class, userIdentifier, userIdentifier);
            return count != null && count > 0;
        } catch (Exception e) {
            logger.error("检查用户是否存在失败，用户标识: {}，错误: {}", userIdentifier, e.getMessage(), e);
            return false;
        }
    }

    /**
     * 统计用户总数。
     *
     * @return users 表中的用户数量
     */
    public int countUsers() {
        try {
            // users 表是当前项目的用户主表，统计结果用于聊天工具回答和验收演示。
            String sql = "SELECT COUNT(*) FROM users";
            Integer count = jdbcTemplate.queryForObject(sql, Integer.class);
            return count == null ? 0 : count;
        } catch (Exception e) {
            logger.error("统计用户数量失败，错误: {}", e.getMessage(), e);
            return 0;
        }
    }
}
