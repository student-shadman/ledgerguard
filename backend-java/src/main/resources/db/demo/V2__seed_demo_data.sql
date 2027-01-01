-- The demo runner consumes these fixtures once, through the normal posting code.
CREATE TABLE demo_fixtures (slot INT PRIMARY KEY, name VARCHAR(80), email VARCHAR(254), opening_paise BIGINT);
INSERT INTO demo_fixtures VALUES
 (0,'Aditi Rao','admin@ledgerguard.demo',0),
 (1,'Kabir Mehta','user@ledgerguard.demo',28500000),
 (2,'Tara Iyer','tara@ledgerguard.demo',16800000);
