-- Millisecond precision: a token issued right after a revocation must not be taken for an old one
ALTER TABLE `users` ADD COLUMN `tokens_valid_from` TIMESTAMP(3) NULL;
