CREATE DATABASE IF NOT EXISTS tripmail_demo CHARACTER SET utf8mb4;
USE tripmail_demo;
CREATE TABLE IF NOT EXISTS users (
    user_id INT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(50) NOT NULL UNIQUE,
    email VARCHAR(100) NOT NULL,
    phone VARCHAR(20),
    create_time DATETIME DEFAULT CURRENT_TIMESTAMP,
    update_time DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_email (email)
);
INSERT INTO users (username, email)
SELECT '小林', 'lin@example.com'
WHERE NOT EXISTS (SELECT 1 FROM users WHERE username='小林');
