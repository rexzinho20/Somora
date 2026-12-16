DROP TABLE IF EXISTS usuarios;
DROP TABLE IF EXISTS mensagens;
CREATE TABLE usuarios (nome TEXT PRIMARY KEY, email TEXT UNIQUE, sal TEXT, hash TEXT, erros INTEGER DEFAULT 0, bloqueado_ate INTEGER DEFAULT 0);
CREATE TABLE IF NOT EXISTS sessoes (token TEXT PRIMARY KEY, nome TEXT, expira INTEGER);
CREATE TABLE IF NOT EXISTS cadastros (ip TEXT, quando INTEGER);
CREATE TABLE mensagens (id TEXT PRIMARY KEY, de TEXT, para TEXT, texto TEXT, titulo TEXT, arquivo TEXT, tipo TEXT, criada INTEGER);
CREATE INDEX idx_msg_para ON mensagens (para, criada);
CREATE INDEX idx_msg_de ON mensagens (de, criada);
