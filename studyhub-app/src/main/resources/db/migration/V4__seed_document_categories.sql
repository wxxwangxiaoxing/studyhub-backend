INSERT INTO sys_dict_type (dict_type, dict_name, status)
VALUES ('doc_category', '文档分类', 0)
ON DUPLICATE KEY UPDATE dict_name = VALUES(dict_name), status = VALUES(status);

INSERT INTO sys_dict_data
    (dict_type, dict_sort, dict_label, dict_value, css_class, is_default, status, remark)
VALUES
    ('doc_category', 1, '后端架构', 1, '', 0, 0, '后端架构与系统设计'),
    ('doc_category', 2, '数据库', 2, '', 0, 0, '数据库与存储'),
    ('doc_category', 3, '前端工程', 3, '', 0, 0, '前端与客户端'),
    ('doc_category', 4, 'AI 工程', 4, '', 0, 0, '人工智能与机器学习'),
    ('doc_category', 5, '工程规范', 5, '', 0, 0, '工程化与研发规范'),
    ('doc_category', 6, '未分类', 6, '', 1, 0, '无法识别分类时的默认值')
ON DUPLICATE KEY UPDATE
    dict_sort = VALUES(dict_sort),
    dict_value = VALUES(dict_value),
    css_class = VALUES(css_class),
    is_default = VALUES(is_default),
    status = VALUES(status),
    remark = VALUES(remark);
