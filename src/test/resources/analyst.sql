insert into app_account(username, password_hash) values ('test-analyst','!') on conflict do nothing;
