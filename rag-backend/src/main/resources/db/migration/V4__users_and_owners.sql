-- Google login (week 4). A document belongs to the user who uploaded it.
-- Documents with owner_id NULL are a shared library everyone can read: the sample files uploaded
-- before login existed, and anything uploaded with the API key (eval scripts).
CREATE TABLE users (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    google_sub    varchar(255) NOT NULL UNIQUE,
    email         varchar(320) NOT NULL,
    name          varchar(255) NOT NULL,
    picture_url   varchar(2048) NOT NULL DEFAULT '',
    created_at    timestamptz  NOT NULL DEFAULT now(),
    last_login_at timestamptz  NOT NULL DEFAULT now()
);

ALTER TABLE documents ADD COLUMN owner_id uuid REFERENCES users (id) ON DELETE CASCADE;
CREATE INDEX idx_documents_owner ON documents (owner_id);

ALTER TABLE chat_logs ADD COLUMN user_id uuid REFERENCES users (id) ON DELETE SET NULL;
CREATE INDEX idx_chat_logs_user_created ON chat_logs (user_id, created_at DESC);
