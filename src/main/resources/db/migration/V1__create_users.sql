-- Customer profiles. The ID is the identity provider's subject.
create table users (
    id          uuid                     primary key,
    name        varchar(120)             not null,
    email       varchar(254)             not null,
    version     bigint                   not null,
    created_at  timestamp with time zone not null,
    updated_at  timestamp with time zone not null,
    constraint uk_users_email unique (email)
);

create index ix_users_created_at on users (created_at, id);

-- Transactional outbox: events saved with the change that caused them, then relayed to Kafka.
create table outbox_messages (
    id            uuid                     primary key,
    topic         varchar(200)             not null,
    message_key   varchar(200)             not null,
    event_type    varchar(200)             not null,
    payload       jsonb                    not null,
    created_at    timestamp with time zone not null,
    published_at  timestamp with time zone,
    attempts      integer                  not null default 0
);

create index ix_outbox_pending on outbox_messages (created_at, id) where published_at is null;
create index ix_outbox_published on outbox_messages (published_at) where published_at is not null;
