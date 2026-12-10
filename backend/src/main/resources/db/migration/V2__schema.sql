CREATE TABLE app_user (
    username      varchar(100) PRIMARY KEY,
    password_hash varchar(100) NOT NULL,
    role          varchar(20)  NOT NULL CHECK (role IN ('REQUESTER', 'APPROVER'))
);

CREATE TABLE category (
    id   bigint PRIMARY KEY,
    code varchar(50)  NOT NULL UNIQUE,
    name varchar(200) NOT NULL
);

CREATE TABLE cost_center (
    id          bigint PRIMARY KEY,
    code        varchar(50)  NOT NULL UNIQUE,
    name        varchar(200) NOT NULL,
    category_id bigint       NOT NULL REFERENCES category (id)
);

CREATE TABLE exchange_rate (
    currency varchar(3)      PRIMARY KEY CHECK (currency ~ '^[A-Z]{3}$'),
    usd_rate numeric(20, 10) NOT NULL CHECK (usd_rate > 0),
    as_of    date           NOT NULL
);

CREATE TABLE investment_application (
    id                 uuid PRIMARY KEY,
    title              varchar(200)    NOT NULL,
    description        varchar(4000)   NOT NULL,
    amount             numeric(19, 2)  NOT NULL CHECK (amount > 0),
    currency           varchar(3)      NOT NULL REFERENCES exchange_rate (currency),
    usd_rate           numeric(20, 10) NOT NULL CHECK (usd_rate > 0),
    cost_center_id     bigint          NOT NULL REFERENCES cost_center (id),
    requested_by       varchar(100)    NOT NULL REFERENCES app_user (username),
    required_approvals int             NOT NULL CHECK (required_approvals >= 1),
    status             varchar(20)     NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    created_at         timestamptz     NOT NULL,
    finalized_at       timestamptz,
    CHECK ((status = 'PENDING') = (finalized_at IS NULL))
);

CREATE INDEX investment_application_status_idx ON investment_application (status, created_at DESC);
CREATE INDEX investment_application_requester_idx ON investment_application (requested_by, created_at DESC);

CREATE TABLE decision (
    id             uuid PRIMARY KEY,
    application_id uuid          NOT NULL REFERENCES investment_application (id),
    approver       varchar(100)  NOT NULL REFERENCES app_user (username),
    type           varchar(10)   NOT NULL CHECK (type IN ('APPROVE', 'REJECT')),
    comment        varchar(1000),
    created_at     timestamptz   NOT NULL,
    UNIQUE (application_id, approver)
);

CREATE TABLE outbox_event (
    id           uuid PRIMARY KEY,
    type         varchar(100) NOT NULL,
    aggregate_id uuid         NOT NULL,
    payload      jsonb        NOT NULL,
    created_at   timestamptz  NOT NULL,
    published_at timestamptz
);

CREATE INDEX outbox_event_unpublished_idx ON outbox_event (created_at) WHERE published_at IS NULL;
