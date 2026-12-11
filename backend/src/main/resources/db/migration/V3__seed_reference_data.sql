-- Every seed user's password is "password" (BCrypt, cost 10).
INSERT INTO app_user (username, password_hash, role) VALUES
    ('alice', '$2a$10$52OHpCV2dmzcnogSWUFCTOfBdeqomsgAjxKLYuUhLDvHI4aGrNcAC', 'REQUESTER'),
    ('frank', '$2a$10$52OHpCV2dmzcnogSWUFCTOfBdeqomsgAjxKLYuUhLDvHI4aGrNcAC', 'REQUESTER'),
    ('bob',   '$2a$10$52OHpCV2dmzcnogSWUFCTOfBdeqomsgAjxKLYuUhLDvHI4aGrNcAC', 'APPROVER'),
    ('carol', '$2a$10$52OHpCV2dmzcnogSWUFCTOfBdeqomsgAjxKLYuUhLDvHI4aGrNcAC', 'APPROVER'),
    ('dave',  '$2a$10$52OHpCV2dmzcnogSWUFCTOfBdeqomsgAjxKLYuUhLDvHI4aGrNcAC', 'APPROVER'),
    ('erin',  '$2a$10$52OHpCV2dmzcnogSWUFCTOfBdeqomsgAjxKLYuUhLDvHI4aGrNcAC', 'APPROVER'),
    ('grace', '$2a$10$52OHpCV2dmzcnogSWUFCTOfBdeqomsgAjxKLYuUhLDvHI4aGrNcAC', 'APPROVER');

INSERT INTO category (id, code, name) VALUES
    (1, 'IT', 'Information technology'),
    (2, 'FAC', 'Facilities'),
    (3, 'MKT', 'Marketing');

INSERT INTO cost_center (id, code, name, category_id) VALUES
    (11, 'IT-OPS', 'IT operations', 1),
    (12, 'IT-DEV', 'Software development', 1),
    (21, 'FAC-HQ', 'Headquarters building', 2),
    (22, 'FAC-WH', 'Warehouse', 2),
    (31, 'MKT-DIG', 'Digital marketing', 3),
    (32, 'MKT-EVT', 'Events', 3);

-- Illustrative rates: USD value of one unit of the currency. Seeded once, never updated.
INSERT INTO exchange_rate (currency, usd_rate, as_of) VALUES
    ('USD', 1.0000000000, DATE '2026-12-01'),
    ('EUR', 1.0800000000, DATE '2026-12-01'),
    ('GBP', 1.2700000000, DATE '2026-12-01'),
    ('MNT', 0.0002941176, DATE '2026-12-01');
