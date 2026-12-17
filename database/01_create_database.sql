CREATE DATABASE IF NOT EXISTS codenexa_db
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;

-- A dedicated user for the application
CREATE USER IF NOT EXISTS 'codenexa_user'@'localhost'
IDENTIFIED BY 'CHANGE_ME';

GRANT ALL PRIVILEGES ON codenexa_db.*
TO 'codenexa_user'@'localhost';
