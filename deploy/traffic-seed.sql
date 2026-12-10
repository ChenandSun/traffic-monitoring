-- 设置 traffic_read_perm、traffic_edit_perm、traffic_demo 和 traffic_oidc_issuer 后，在目标应用库中执行。
UPDATE sys_user SET password = '';

INSERT INTO sys_role (role_id, role_name, role_key, role_sort, status)
VALUES (810001, '现场操作员', 'traffic_operator', 10, '0');

INSERT INTO sys_menu (menu_id, menu_name, parent_id, order_num, path, component, menu_type, perms, icon)
VALUES (810010, '现场业务', 0, 0, 'traffic', NULL, 'M', '', 'monitor'),
       (810011, '任务队列', 810010, 1, 'queue', 'traffic/queue', 'C', 'traffic:queue:list', 'time-range'),
       (810012, '查看业务', 810010, 2, '', NULL, 'F', @traffic_read_perm, '#'),
       (810013, '处理业务', 810010, 3, '', NULL, 'F', @traffic_edit_perm, '#');

INSERT INTO sys_role_menu (role_id, menu_id)
VALUES (810001,810010), (810001,810011), (810001,810012), (810001,810013);

INSERT INTO sys_user (user_id, dept_id, user_name, nick_name)
SELECT 810001, 103, 'operator', '现场操作员' WHERE @traffic_demo = 1;

INSERT INTO sys_user_role (user_id, role_id)
SELECT 810001, 810001 WHERE @traffic_demo = 1;

INSERT INTO traffic_oidc_account (issuer, subject, user_id)
SELECT @traffic_oidc_issuer, '4d354319-e59a-4445-9134-fe42ce71cb2c', 810001 WHERE @traffic_demo = 1;
