-- 在已初始化的 StudyHub 数据库中执行此脚本，可重复执行。
INSERT IGNORE INTO `honor_badge_def`
  (`code`, `name`, `description`, `category`, `tier`, `image_path`, `target_value`, `is_manual`)
VALUES
  ('FIRST_DOC', '初露锋芒', '首次公开发布一篇学习文档', '知识沉淀', 0, '/badges/badge-doc.jpg', 1, 0),
  ('ATTACHMENT_SHARER', '资料分享官', '公开发布五篇附带 PDF 或图片的学习文档', '知识沉淀', 1, '/badges/badge-archive.jpg', 5, 0),
  ('PROLIFIC_AUTHOR', '笔耕不辍', '累计公开发布十篇不同的学习文档', '知识沉淀', 2, '/badges/badge-doc.jpg', 10, 0),
  ('CIRCLE_PIONEER', '破冰者', '加入圈子后首次发帖或回复', '圈子讨论', 0, '/badges/badge-circle.jpg', 1, 0),
  ('HELPFUL_MENTOR', '热心答疑', '在他人文档或话题下累计发表二十条有效评论或回复', '圈子讨论', 1, '/badges/badge-circle.jpg', 20, 0),
  ('ESSENCE_CREATOR', '圈内灯塔', '有一篇话题由其他有权限的圈主或管理员置顶', '圈子讨论', 2, '/badges/badge-circle.jpg', 1, 0),
  ('FIRST_APPLAUSE', '初获认可', '公开文档累计获得其他用户的十个有效点赞', '社区影响', 0, '/badges/badge-impact.jpg', 10, 0),
  ('COMMUNITY_BUILDER', '社区共建者', '对平台文档、社区治理或圈子建设有突出贡献，由管理员授予', 'AI 与共建', 3, '/badges/badge-ai.jpg', 1, 1);
