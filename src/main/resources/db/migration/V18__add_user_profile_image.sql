-- =====================================================================
-- V18: 마이페이지 프로필 이미지
--  - 이미지는 저장소(운영 S3, 로컬 MinIO)에 두고 DB에는 key만 저장한다. 없으면 기본 이미지
-- =====================================================================

ALTER TABLE users ADD COLUMN profile_image_key varchar(255);

COMMENT ON COLUMN users.profile_image_key IS '프로필 이미지의 저장소 key (profile-images/{userId}/{ULID}.{확장자}), 없으면 기본 이미지';
