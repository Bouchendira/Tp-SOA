USE `employee-schema`;

CREATE TABLE IF NOT EXISTS employee (
    emp_id INT NOT NULL AUTO_INCREMENT,
    first_name VARCHAR(45),
    last_name VARCHAR(45),
    email_id VARCHAR(45),
    PRIMARY KEY (emp_id)
);
