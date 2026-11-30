-- PixRoom 数据库结构快照（MySQL 8，由 mysqldump --no-data 生成；运行源为 Flyway V1..V16）
--
-- Host: localhost    Database: pixroom
-- ------------------------------------------------------
-- Server version	8.0.46

/*!40101 SET @OLD_CHARACTER_SET_CLIENT=@@CHARACTER_SET_CLIENT */;
/*!40101 SET @OLD_CHARACTER_SET_RESULTS=@@CHARACTER_SET_RESULTS */;
/*!40101 SET @OLD_COLLATION_CONNECTION=@@COLLATION_CONNECTION */;
/*!50503 SET NAMES utf8mb4 */;
/*!40103 SET @OLD_TIME_ZONE=@@TIME_ZONE */;
/*!40103 SET TIME_ZONE='+00:00' */;
/*!40014 SET @OLD_UNIQUE_CHECKS=@@UNIQUE_CHECKS, UNIQUE_CHECKS=0 */;
/*!40014 SET @OLD_FOREIGN_KEY_CHECKS=@@FOREIGN_KEY_CHECKS, FOREIGN_KEY_CHECKS=0 */;
/*!40101 SET @OLD_SQL_MODE=@@SQL_MODE, SQL_MODE='NO_AUTO_VALUE_ON_ZERO' */;
/*!40111 SET @OLD_SQL_NOTES=@@SQL_NOTES, SQL_NOTES=0 */;

--
-- Table structure for table `ai_conversation`
--

DROP TABLE IF EXISTS `ai_conversation`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ai_conversation` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `pet_id` bigint DEFAULT NULL,
  `scene` varchar(16) NOT NULL DEFAULT 'PET_CHAT',
  `title` varchar(80) DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_ai_conv_user` (`user_id`,`updated_at`),
  KEY `fk_conv_pet` (`pet_id`),
  CONSTRAINT `fk_conv_pet` FOREIGN KEY (`pet_id`) REFERENCES `pet` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_conv_user` FOREIGN KEY (`user_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB AUTO_INCREMENT=8 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `ai_message`
--

DROP TABLE IF EXISTS `ai_message`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `ai_message` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `conversation_id` bigint NOT NULL,
  `role` varchar(10) NOT NULL,
  `content` text NOT NULL,
  `model` varchar(60) DEFAULT NULL,
  `prompt_tokens` int DEFAULT NULL,
  `completion_tokens` int DEFAULT NULL,
  `latency_ms` int DEFAULT NULL,
  `status` varchar(16) NOT NULL DEFAULT 'OK',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_ai_msg_conv` (`conversation_id`,`id`),
  CONSTRAINT `fk_msg_conv` FOREIGN KEY (`conversation_id`) REFERENCES `ai_conversation` (`id`) ON DELETE CASCADE,
  CONSTRAINT `ck_msg_role` CHECK ((`role` in (_utf8mb4'user',_utf8mb4'assistant'))),
  CONSTRAINT `ck_msg_status` CHECK ((`status` in (_utf8mb4'OK',_utf8mb4'FAILED',_utf8mb4'ABORTED')))
) ENGINE=InnoDB AUTO_INCREMENT=15 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `app_user`
--

DROP TABLE IF EXISTS `app_user`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `app_user` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `username` varchar(40) NOT NULL,
  `password_hash` varchar(100) NOT NULL,
  `nickname` varchar(40) NOT NULL,
  `avatar_media_id` bigint DEFAULT NULL,
  `bio` varchar(160) DEFAULT NULL,
  `role` varchar(16) NOT NULL DEFAULT 'USER',
  `status` varchar(16) NOT NULL DEFAULT 'ACTIVE',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_username` (`username`),
  KEY `idx_user_status` (`status`),
  KEY `fk_user_avatar` (`avatar_media_id`),
  CONSTRAINT `fk_user_avatar` FOREIGN KEY (`avatar_media_id`) REFERENCES `media_asset` (`id`) ON DELETE SET NULL,
  CONSTRAINT `ck_user_role` CHECK ((`role` in (_utf8mb4'USER',_utf8mb4'ADMIN'))),
  CONSTRAINT `ck_user_status` CHECK ((`status` in (_utf8mb4'ACTIVE',_utf8mb4'BANNED')))
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `community_post`
--

DROP TABLE IF EXISTS `community_post`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `community_post` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `type` varchar(16) NOT NULL,
  `title` varchar(60) NOT NULL,
  `caption` varchar(500) DEFAULT NULL,
  `room_id` bigint DEFAULT NULL,
  `component_id` bigint DEFAULT NULL,
  `media_id` bigint DEFAULT NULL,
  `pet_id` bigint DEFAULT NULL,
  `source_post_id` bigint DEFAULT NULL,
  `status` varchar(16) NOT NULL DEFAULT 'ACTIVE',
  `like_count` int NOT NULL DEFAULT '0',
  `comment_count` int NOT NULL DEFAULT '0',
  `collect_count` int NOT NULL DEFAULT '0',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_post_feed` (`status`,`created_at`,`id`),
  KEY `idx_post_user` (`user_id`,`created_at`),
  KEY `idx_post_component` (`component_id`),
  KEY `idx_post_room` (`room_id`),
  KEY `fk_post_media` (`media_id`),
  KEY `fk_post_pet` (`pet_id`),
  KEY `fk_post_source` (`source_post_id`),
  CONSTRAINT `fk_post_component` FOREIGN KEY (`component_id`) REFERENCES `pixel_component` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_post_media` FOREIGN KEY (`media_id`) REFERENCES `media_asset` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_post_pet` FOREIGN KEY (`pet_id`) REFERENCES `pet` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_post_room` FOREIGN KEY (`room_id`) REFERENCES `room` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_post_source` FOREIGN KEY (`source_post_id`) REFERENCES `community_post` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_post_user` FOREIGN KEY (`user_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE,
  CONSTRAINT `ck_post_status` CHECK ((`status` in (_utf8mb4'ACTIVE',_utf8mb4'HIDDEN',_utf8mb4'REMOVED'))),
  CONSTRAINT `ck_post_type` CHECK ((`type` in (_utf8mb4'ROOM',_utf8mb4'COMPONENT',_utf8mb4'MOMENT')))
) ENGINE=InnoDB AUTO_INCREMENT=6 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `content_report`
--

DROP TABLE IF EXISTS `content_report`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `content_report` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `reporter_id` bigint NOT NULL,
  `target_type` varchar(16) NOT NULL,
  `target_id` bigint NOT NULL,
  `reason` varchar(32) NOT NULL,
  `detail` varchar(500) DEFAULT NULL,
  `status` varchar(16) NOT NULL DEFAULT 'OPEN',
  `handled_by` bigint DEFAULT NULL,
  `handled_at` datetime(3) DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_report_status` (`status`,`created_at`),
  KEY `idx_report_target` (`target_type`,`target_id`),
  KEY `idx_report_reporter` (`reporter_id`,`created_at`),
  CONSTRAINT `fk_report_reporter` FOREIGN KEY (`reporter_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE,
  CONSTRAINT `ck_report_status` CHECK ((`status` in (_utf8mb4'OPEN',_utf8mb4'RESOLVED',_utf8mb4'REJECTED'))),
  CONSTRAINT `ck_report_target` CHECK ((`target_type` in (_utf8mb4'POST',_utf8mb4'COMPONENT',_utf8mb4'USER')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `media_asset`
--

DROP TABLE IF EXISTS `media_asset`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `media_asset` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `owner_id` bigint NOT NULL,
  `kind` varchar(20) NOT NULL,
  `storage_path` varchar(255) NOT NULL,
  `mime` varchar(40) NOT NULL,
  `width` int NOT NULL,
  `height` int NOT NULL,
  `bytes` int NOT NULL,
  `sha256` char(64) NOT NULL,
  `visibility` varchar(16) NOT NULL DEFAULT 'PUBLIC',
  `status` varchar(16) NOT NULL DEFAULT 'ACTIVE',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_media_owner` (`owner_id`,`created_at`),
  KEY `idx_media_sha` (`sha256`),
  CONSTRAINT `fk_media_owner` FOREIGN KEY (`owner_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE,
  CONSTRAINT `ck_media_kind` CHECK ((`kind` in (_utf8mb4'AVATAR',_utf8mb4'POST',_utf8mb4'ROOM_SNAPSHOT'))),
  CONSTRAINT `ck_media_status` CHECK ((`status` in (_utf8mb4'ACTIVE',_utf8mb4'DELETED'))),
  CONSTRAINT `ck_media_visibility` CHECK ((`visibility` in (_utf8mb4'PUBLIC',_utf8mb4'PRIVATE')))
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `pet`
--

DROP TABLE IF EXISTS `pet`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pet` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `name` varchar(20) NOT NULL,
  `species` varchar(20) NOT NULL DEFAULT 'WHALE',
  `palette_json` json NOT NULL,
  `level` int NOT NULL DEFAULT '1',
  `exp` int NOT NULL DEFAULT '0',
  `mood` int NOT NULL DEFAULT '70',
  `energy` int NOT NULL DEFAULT '80',
  `hunger` int NOT NULL DEFAULT '20',
  `last_tick_at` datetime(3) NOT NULL,
  `last_feed_at` datetime(3) DEFAULT NULL,
  `last_pet_at` datetime(3) DEFAULT NULL,
  `last_play_at` datetime(3) DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pet_user` (`user_id`),
  CONSTRAINT `fk_pet_user` FOREIGN KEY (`user_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `pet_action_log`
--

DROP TABLE IF EXISTS `pet_action_log`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pet_action_log` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `pet_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `action` varchar(16) NOT NULL,
  `delta_exp` int NOT NULL DEFAULT '0',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_action_pet` (`pet_id`,`created_at`),
  KEY `idx_action_user` (`user_id`,`created_at`),
  CONSTRAINT `fk_action_pet` FOREIGN KEY (`pet_id`) REFERENCES `pet` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_action_user` FOREIGN KEY (`user_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE,
  CONSTRAINT `ck_action_type` CHECK ((`action` in (_utf8mb4'FEED',_utf8mb4'PET',_utf8mb4'PLAY')))
) ENGINE=InnoDB AUTO_INCREMENT=5 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `pet_diary`
--

DROP TABLE IF EXISTS `pet_diary`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pet_diary` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `pet_id` bigint NOT NULL,
  `title` varchar(60) DEFAULT NULL,
  `content` varchar(1000) NOT NULL,
  `mood` varchar(16) DEFAULT NULL,
  `diary_date` date NOT NULL,
  `media_id` bigint DEFAULT NULL,
  `post_id` bigint DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_diary_user_date` (`user_id`,`diary_date`,`id`),
  KEY `idx_diary_pet` (`pet_id`,`diary_date`),
  KEY `fk_diary_media` (`media_id`),
  KEY `fk_diary_post` (`post_id`),
  CONSTRAINT `fk_diary_media` FOREIGN KEY (`media_id`) REFERENCES `media_asset` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_diary_pet` FOREIGN KEY (`pet_id`) REFERENCES `pet` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_diary_post` FOREIGN KEY (`post_id`) REFERENCES `community_post` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_diary_user` FOREIGN KEY (`user_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE,
  CONSTRAINT `ck_diary_mood` CHECK (((`mood` is null) or (`mood` in (_utf8mb4'HAPPY',_utf8mb4'CALM',_utf8mb4'TIRED',_utf8mb4'EXCITED'))))
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `pet_interaction_line`
--

DROP TABLE IF EXISTS `pet_interaction_line`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pet_interaction_line` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `component_id` bigint NOT NULL,
  `line_text` varchar(120) NOT NULL,
  `model_name` varchar(60) DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_pet_line_user_component` (`user_id`,`component_id`),
  KEY `idx_pet_line_component` (`component_id`),
  CONSTRAINT `fk_pet_line_component` FOREIGN KEY (`component_id`) REFERENCES `pixel_component` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_pet_line_user` FOREIGN KEY (`user_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `pet_life_event`
--

DROP TABLE IF EXISTS `pet_life_event`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pet_life_event` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `pet_id` bigint NOT NULL,
  `scene` varchar(16) NOT NULL DEFAULT 'HOME',
  `event_type` varchar(24) NOT NULL,
  `origin` varchar(16) NOT NULL,
  `title` varchar(80) NOT NULL,
  `detail` varchar(300) DEFAULT NULL,
  `component_id` bigint DEFAULT NULL,
  `dedupe_key` char(64) NOT NULL,
  `occurred_at` datetime(3) NOT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `memory_state` varchar(16) NOT NULL DEFAULT 'SKIPPED',
  `memory_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_life_dedupe` (`user_id`,`dedupe_key`),
  KEY `idx_life_user_time` (`user_id`,`occurred_at`),
  KEY `idx_life_pet_time` (`pet_id`,`occurred_at`),
  KEY `fk_life_component` (`component_id`),
  CONSTRAINT `fk_life_component` FOREIGN KEY (`component_id`) REFERENCES `pixel_component` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_life_pet` FOREIGN KEY (`pet_id`) REFERENCES `pet` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_life_user` FOREIGN KEY (`user_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB AUTO_INCREMENT=14 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `pet_memory`
--

DROP TABLE IF EXISTS `pet_memory`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pet_memory` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `pet_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `type` varchar(16) NOT NULL,
  `content` varchar(500) NOT NULL,
  `source` varchar(16) NOT NULL DEFAULT 'USER',
  `visibility` varchar(16) NOT NULL DEFAULT 'AI',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `importance` tinyint NOT NULL DEFAULT '3' COMMENT '1-5，手动记忆默认 3',
  `last_used_at` datetime(3) DEFAULT NULL COMMENT '最近一次被检索进提示词',
  `use_count` int NOT NULL DEFAULT '0' COMMENT '被检索次数',
  `dedupe_key` char(64) DEFAULT NULL COMMENT 'type + 归一化内容的 SHA-256',
  `source_ref` varchar(64) DEFAULT NULL COMMENT '来源，如 CHAT/DIARY:12/ACTION:FEED',
  `valid_to` datetime(3) DEFAULT NULL COMMENT '非空表示已失效（Zep 风格）',
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_memory_dedupe` (`user_id`,`dedupe_key`),
  KEY `idx_memory_pet` (`pet_id`,`created_at`),
  KEY `idx_memory_user` (`user_id`),
  KEY `idx_memory_rank` (`user_id`,`valid_to`,`importance`,`last_used_at`),
  CONSTRAINT `fk_memory_pet` FOREIGN KEY (`pet_id`) REFERENCES `pet` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_memory_user` FOREIGN KEY (`user_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE,
  CONSTRAINT `ck_memory_source` CHECK ((`source` in (_utf8mb4'USER',_utf8mb4'AI',_utf8mb4'WORLD',_utf8mb4'SYSTEM'))),
  CONSTRAINT `ck_memory_type` CHECK ((`type` in (_utf8mb4'GOAL',_utf8mb4'PREFERENCE',_utf8mb4'EVENT',_utf8mb4'FACT'))),
  CONSTRAINT `ck_memory_visibility` CHECK ((`visibility` in (_utf8mb4'AI',_utf8mb4'PRIVATE')))
) ENGINE=InnoDB AUTO_INCREMENT=8 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `pet_relationship`
--

DROP TABLE IF EXISTS `pet_relationship`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pet_relationship` (
  `user_id` bigint NOT NULL,
  `affinity` int NOT NULL DEFAULT '10',
  `trust` int NOT NULL DEFAULT '5',
  `missing` int NOT NULL DEFAULT '0',
  `boredom` int NOT NULL DEFAULT '0',
  `curiosity` int NOT NULL DEFAULT '60',
  `chat_count` int NOT NULL DEFAULT '0',
  `last_seen_at` datetime(3) DEFAULT NULL,
  `last_chat_at` datetime(3) DEFAULT NULL,
  `last_greeted_at` datetime(3) DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`user_id`),
  CONSTRAINT `fk_relationship_user` FOREIGN KEY (`user_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `pixel_component`
--

DROP TABLE IF EXISTS `pixel_component`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `pixel_component` (
  `kind` varchar(8) NOT NULL DEFAULT 'SOLID',
  `is_template` tinyint NOT NULL DEFAULT 0,
  `color_slots_json` json DEFAULT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `author_id` bigint NOT NULL,
  `name` varchar(20) NOT NULL,
  `category` varchar(16) NOT NULL,
  `width` int NOT NULL,
  `height` int NOT NULL,
  `palette_json` json NOT NULL,
  `pixels_json` json NOT NULL,
  `anchor_x` int NOT NULL DEFAULT '0',
  `anchor_y` int NOT NULL DEFAULT '0',
  `footprint_w` int NOT NULL DEFAULT '1',
  `footprint_h` int NOT NULL DEFAULT '1',
  `layer` tinyint NOT NULL DEFAULT '3',
  `tags_json` json DEFAULT NULL,
  `visibility` varchar(16) NOT NULL DEFAULT 'PRIVATE',
  `status` varchar(16) NOT NULL DEFAULT 'DRAFT',
  `remix_of` bigint DEFAULT NULL,
  `usage_count` int NOT NULL DEFAULT '0',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_component_public` (`status`,`visibility`,`category`,`created_at`),
  KEY `idx_component_author` (`author_id`,`status`),
  KEY `idx_component_remix` (`remix_of`),
  CONSTRAINT `fk_component_author` FOREIGN KEY (`author_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_component_remix` FOREIGN KEY (`remix_of`) REFERENCES `pixel_component` (`id`) ON DELETE SET NULL,
  CONSTRAINT `ck_component_category` CHECK ((`category` in (_utf8mb4'FURNITURE',_utf8mb4'WALL',_utf8mb4'FLOOR',_utf8mb4'TOY'))),
  CONSTRAINT `ck_component_footprint` CHECK (((`footprint_w` between 1 and 4) and (`footprint_h` between 1 and 4))),
  CONSTRAINT `ck_component_layer` CHECK ((`layer` between 0 and 3)),
  CONSTRAINT `ck_component_size` CHECK (((`width` between 8 and 32) and (`height` between 8 and 32))),
  CONSTRAINT `ck_component_status` CHECK ((`status` in (_utf8mb4'DRAFT',_utf8mb4'ACTIVE',_utf8mb4'HIDDEN'))),
  CONSTRAINT `ck_component_visibility` CHECK ((`visibility` in (_utf8mb4'PRIVATE',_utf8mb4'PUBLIC')))
) ENGINE=InnoDB AUTO_INCREMENT=27 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `post_collect`
--

DROP TABLE IF EXISTS `post_collect`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `post_collect` (
  `post_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`post_id`,`user_id`),
  KEY `idx_collect_user` (`user_id`,`created_at`),
  CONSTRAINT `fk_collect_post` FOREIGN KEY (`post_id`) REFERENCES `community_post` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_collect_user` FOREIGN KEY (`user_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `post_comment`
--

DROP TABLE IF EXISTS `post_comment`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `post_comment` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `post_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `content` varchar(500) NOT NULL,
  `status` varchar(16) NOT NULL DEFAULT 'ACTIVE',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_comment_post` (`post_id`,`status`,`created_at`),
  KEY `idx_comment_user` (`user_id`,`created_at`),
  CONSTRAINT `fk_comment_post` FOREIGN KEY (`post_id`) REFERENCES `community_post` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_comment_user` FOREIGN KEY (`user_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE,
  CONSTRAINT `ck_comment_status` CHECK ((`status` in (_utf8mb4'ACTIVE',_utf8mb4'HIDDEN')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `post_like`
--

DROP TABLE IF EXISTS `post_like`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `post_like` (
  `post_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`post_id`,`user_id`),
  KEY `idx_like_user` (`user_id`,`created_at`),
  CONSTRAINT `fk_like_post` FOREIGN KEY (`post_id`) REFERENCES `community_post` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_like_user` FOREIGN KEY (`user_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `private_world`
--

DROP TABLE IF EXISTS `private_world`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `private_world` (
  `user_id` bigint NOT NULL,
  `version` bigint NOT NULL DEFAULT '1',
  `state_json` longtext NOT NULL,
  PRIMARY KEY (`user_id`),
  CONSTRAINT `fk_world_user` FOREIGN KEY (`user_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `room`
--

DROP TABLE IF EXISTS `room`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `room` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `name` varchar(40) NOT NULL,
  `width` int NOT NULL DEFAULT '24',
  `height` int NOT NULL DEFAULT '16',
  `wall_style` varchar(32) NOT NULL DEFAULT 'night',
  `floor_style` varchar(32) NOT NULL DEFAULT 'wood',
  `version` int NOT NULL DEFAULT '1',
  `visibility` varchar(16) NOT NULL DEFAULT 'PRIVATE',
  `source_room_id` bigint DEFAULT NULL,
  `source_user_id` bigint DEFAULT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_room_user` (`user_id`),
  KEY `idx_room_public` (`visibility`,`updated_at`),
  KEY `fk_room_source` (`source_room_id`),
  CONSTRAINT `fk_room_source` FOREIGN KEY (`source_room_id`) REFERENCES `room` (`id`) ON DELETE SET NULL,
  CONSTRAINT `fk_room_user` FOREIGN KEY (`user_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE,
  CONSTRAINT `ck_room_size` CHECK (((`width` = 20) and (`height` = 14)) or ((`width` = 24) and (`height` = 16))),
  CONSTRAINT `ck_room_visibility` CHECK ((`visibility` in (_utf8mb4'PRIVATE',_utf8mb4'PUBLIC')))
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `room_placement`
--

DROP TABLE IF EXISTS `room_placement`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `room_placement` (
  `palette_override_json` json DEFAULT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `room_id` bigint NOT NULL,
  `component_id` bigint NOT NULL,
  `x` int NOT NULL,
  `y` int NOT NULL,
  `layer` tinyint NOT NULL DEFAULT '3',
  `rotation` smallint NOT NULL DEFAULT '0',
  `z_index` int NOT NULL DEFAULT '0',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_placement_room` (`room_id`,`layer`,`z_index`),
  KEY `idx_placement_component` (`component_id`),
  CONSTRAINT `fk_placement_component` FOREIGN KEY (`component_id`) REFERENCES `pixel_component` (`id`) ON DELETE RESTRICT,
  CONSTRAINT `fk_placement_room` FOREIGN KEY (`room_id`) REFERENCES `room` (`id`) ON DELETE CASCADE,
  CONSTRAINT `ck_placement_layer` CHECK ((`layer` between 0 and 3)),
  CONSTRAINT `ck_placement_rotation` CHECK ((`rotation` in (0,90,180,270))),
  CONSTRAINT `ck_placement_xy` CHECK (((`x` between 0 and 23) and (`y` between 0 and 15)))
) ENGINE=InnoDB AUTO_INCREMENT=38 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `user_ai_setting`
--

DROP TABLE IF EXISTS `user_ai_setting`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `user_ai_setting` (
  `user_id` bigint NOT NULL,
  `provider` varchar(20) NOT NULL DEFAULT 'ZHIPU',
  `base_url` varchar(255) NOT NULL,
  `completions_path` varchar(120) NOT NULL DEFAULT '/v4/chat/completions',
  `model` varchar(60) NOT NULL,
  `api_key_cipher` varchar(512) NOT NULL,
  `api_key_mask` varchar(16) NOT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`user_id`),
  CONSTRAINT `fk_user_ai_user` FOREIGN KEY (`user_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE,
  CONSTRAINT `ck_user_ai_provider` CHECK ((`provider` in (_utf8mb4'ZHIPU',_utf8mb4'DEEPSEEK',_utf8mb4'OPENAI',_utf8mb4'OLLAMA',_utf8mb4'CUSTOM')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `user_component`
--

DROP TABLE IF EXISTS `user_component`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `user_component` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `component_id` bigint NOT NULL,
  `source` varchar(16) NOT NULL,
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_component` (`user_id`,`component_id`),
  KEY `idx_uc_component` (`component_id`),
  CONSTRAINT `fk_uc_component` FOREIGN KEY (`component_id`) REFERENCES `pixel_component` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_uc_user` FOREIGN KEY (`user_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE,
  CONSTRAINT `ck_uc_source` CHECK ((`source` in (_utf8mb4'CREATED',_utf8mb4'IMPORTED',_utf8mb4'REMIX')))
) ENGINE=InnoDB AUTO_INCREMENT=36 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- Table structure for table `world_souvenir`
--

DROP TABLE IF EXISTS `world_souvenir`;
/*!40101 SET @saved_cs_client     = @@character_set_client */;
/*!50503 SET character_set_client = utf8mb4 */;
CREATE TABLE `world_souvenir` (
  `user_id` bigint NOT NULL,
  `template` varchar(32) NOT NULL,
  `component_id` bigint NOT NULL,
  PRIMARY KEY (`user_id`,`template`),
  KEY `fk_souvenir_component` (`component_id`),
  CONSTRAINT `fk_souvenir_component` FOREIGN KEY (`component_id`) REFERENCES `pixel_component` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_souvenir_user` FOREIGN KEY (`user_id`) REFERENCES `app_user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
/*!40101 SET character_set_client = @saved_cs_client */;

--
-- V12 小鲸自主生活：运行状态、念头、计划、步骤、模型运行与证据
--

-- 小鲸自主生活 L1：运行状态、念头、计划、步骤、模型运行与证据
-- 依赖 V10 private_world / V9 pet_life_event / pet_memory；不建立第二套位置或事实表。
-- V13 追加 activity_level：用户可选安静/正常/活泼三档，只影响规划节奏。

CREATE TABLE pet_life_runtime (
    user_id BIGINT NOT NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    context_revision BIGINT NOT NULL DEFAULT 1,
    next_wake_at DATETIME(3) NOT NULL,
    lease_owner VARCHAR(64) NULL,
    lease_until DATETIME(3) NULL,
    active_plan_id BIGINT NULL,
    last_plan_at DATETIME(3) NULL,
    last_seen_at DATETIME(3) NULL,
    background_window_hours INT NOT NULL DEFAULT 24,
    activity_level VARCHAR(16) NOT NULL DEFAULT 'NORMAL',
    pending_request VARCHAR(160) NULL,
    pending_request_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (user_id),
    KEY idx_life_runtime_due (next_wake_at, enabled),
    CONSTRAINT fk_life_runtime_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_life_runtime_window CHECK (background_window_hours BETWEEN 0 AND 168),
    CONSTRAINT ck_life_runtime_activity CHECK (activity_level IN ('QUIET', 'NORMAL', 'LIVELY'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE pet_thought (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    text VARCHAR(200) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    plan_id BIGINT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    generation_source VARCHAR(16) NOT NULL DEFAULT 'MODEL',
    persona_version VARCHAR(24) NOT NULL,
    created_at DATETIME(3) NOT NULL,
    expires_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_thought_user_active (user_id, status, expires_at),
    CONSTRAINT fk_thought_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_thought_kind CHECK (kind IN ('INTENTION', 'REFLECTION')),
    CONSTRAINT ck_thought_status CHECK (status IN ('ACTIVE', 'EXPIRED', 'CANCELLED')),
    CONSTRAINT ck_thought_source CHECK (generation_source IN ('MODEL', 'USER'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE pet_plan (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    thought_id BIGINT NOT NULL,
    goal VARCHAR(120) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    origin VARCHAR(16) NOT NULL DEFAULT 'MODEL',
    context_revision BIGINT NOT NULL,
    room_version INT NULL,
    expires_at DATETIME(3) NOT NULL,
    cancel_reason VARCHAR(160) NULL,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    completed_at DATETIME(3) NULL,
    PRIMARY KEY (id),
    KEY idx_plan_user_status (user_id, status, expires_at),
    CONSTRAINT fk_plan_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_plan_thought FOREIGN KEY (thought_id) REFERENCES pet_thought (id) ON DELETE CASCADE,
    CONSTRAINT ck_plan_status CHECK (status IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED', 'CANCELLED', 'EXPIRED')),
    CONSTRAINT ck_plan_origin CHECK (origin IN ('MODEL', 'USER'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE pet_plan_step (
    id BIGINT NOT NULL AUTO_INCREMENT,
    plan_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    step_index INT NOT NULL,
    type VARCHAR(16) NOT NULL,
    payload_json LONGTEXT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    started_at DATETIME(3) NULL,
    completed_at DATETIME(3) NULL,
    result_event_id BIGINT NULL,
    failure_code VARCHAR(32) NULL,
    failure_detail VARCHAR(160) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_plan_step_index (user_id, plan_id, step_index),
    KEY idx_step_plan_status (plan_id, status),
    CONSTRAINT fk_step_plan FOREIGN KEY (plan_id) REFERENCES pet_plan (id) ON DELETE CASCADE,
    CONSTRAINT fk_step_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_step_type CHECK (type IN ('TRAVEL', 'ACTIVITY', 'WAIT', 'DECORATE', 'PROPOSE_BUILDING')),
    CONSTRAINT ck_step_status CHECK (status IN ('PENDING', 'RUNNING', 'SUCCEEDED', 'FAILED', 'CANCELLED'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE pet_ai_run (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    purpose VARCHAR(24) NOT NULL,
    trigger_key VARCHAR(64) NOT NULL,
    model VARCHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL,
    prompt_version VARCHAR(24) NOT NULL,
    latency_ms INT NOT NULL DEFAULT 0,
    failure_code VARCHAR(32) NULL,
    response_summary VARCHAR(200) NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_ai_run_user_time (user_id, created_at),
    KEY idx_ai_run_status (status, created_at),
    CONSTRAINT fk_ai_run_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE pet_life_evidence (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    owner_type VARCHAR(16) NOT NULL,
    owner_id BIGINT NOT NULL,
    source_type VARCHAR(16) NOT NULL,
    source_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_evidence_owner (user_id, owner_type, owner_id),
    KEY idx_evidence_source (user_id, source_type, source_id),
    CONSTRAINT fk_evidence_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT ck_evidence_owner CHECK (owner_type IN ('THOUGHT', 'PLAN')),
    CONSTRAINT ck_evidence_source CHECK (source_type IN ('EVENT', 'MEMORY'))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- V14 每日回顾：每用户每天最多一次，记录来源事件与暂时兴趣。
CREATE TABLE pet_daily_reflection (
    user_id BIGINT NOT NULL,
    reflection_day DATE NOT NULL,
    status VARCHAR(20) NOT NULL,
    summary VARCHAR(600) NULL,
    interest VARCHAR(160) NULL,
    share_text VARCHAR(200) NULL,
    evidence_json TEXT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, reflection_day)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- V15 模型用量：只记录 token 用量，不保存 Key 或提示词。
CREATE TABLE pet_model_usage (
    id VARCHAR(36) NOT NULL,
    user_id BIGINT NOT NULL,
    purpose VARCHAR(24) NOT NULL,
    input_tokens INT NULL,
    output_tokens INT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_model_usage_user_time (user_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

--
-- Dumping routines for database 'pixroom_worldcheck'
--
/*!40103 SET TIME_ZONE=@OLD_TIME_ZONE */;

/*!40101 SET SQL_MODE=@OLD_SQL_MODE */;
/*!40014 SET FOREIGN_KEY_CHECKS=@OLD_FOREIGN_KEY_CHECKS */;
/*!40014 SET UNIQUE_CHECKS=@OLD_UNIQUE_CHECKS */;
/*!40101 SET CHARACTER_SET_CLIENT=@OLD_CHARACTER_SET_CLIENT */;
/*!40101 SET CHARACTER_SET_RESULTS=@OLD_CHARACTER_SET_RESULTS */;
/*!40101 SET COLLATION_CONNECTION=@OLD_COLLATION_CONNECTION */;
/*!40111 SET SQL_NOTES=@OLD_SQL_NOTES */;

-- Dump completed on 2026-11-04 23:35:27

-- M3 / V19 structure
CREATE TABLE pixel_component_part (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 component_id BIGINT NOT NULL,
 part_key VARCHAR(40) NOT NULL,
 role VARCHAR(8) NOT NULL DEFAULT 'STATIC',
 offset_x INT NOT NULL DEFAULT 0, offset_y INT NOT NULL DEFAULT 0,
 width INT NOT NULL, height INT NOT NULL,
 palette_json JSON NOT NULL, pixels_json JSON NOT NULL,
 z INT NOT NULL DEFAULT 0,
 anim_type VARCHAR(12) NOT NULL DEFAULT 'NONE', anim_json JSON NULL, color_slot VARCHAR(40) NULL,
 CONSTRAINT fk_part_component FOREIGN KEY (component_id) REFERENCES pixel_component(id) ON DELETE CASCADE,
 CONSTRAINT uk_component_part UNIQUE (component_id, part_key),
 CONSTRAINT ck_part_size CHECK (width BETWEEN 1 AND 32 AND height BETWEEN 1 AND 32),
 CONSTRAINT ck_part_role CHECK (role IN ('STATIC','MOVABLE','SLOT')),
 CONSTRAINT ck_part_anim CHECK (anim_type IN ('NONE','OSCILLATE','ROTATE','FRAME','SWAY','PARTICLE')),
 INDEX idx_part_z (component_id,z)
);
CREATE TABLE interaction_point (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 component_id BIGINT NULL, template_code VARCHAR(64) NULL, scene_code VARCHAR(16) NULL,
 type VARCHAR(32) NOT NULL, part_key VARCHAR(40) NULL,
 approach_dx DOUBLE NOT NULL DEFAULT 0, approach_dy DOUBLE NOT NULL DEFAULT 0,
 anchor_dx DOUBLE NOT NULL DEFAULT 0, anchor_dy DOUBLE NOT NULL DEFAULT 0,
 facing VARCHAR(8) NOT NULL DEFAULT 'left', actor_clip VARCHAR(40) NULL, prop_clip VARCHAR(40) NULL,
 duration_ms BIGINT NULL, priority INT NOT NULL DEFAULT 0, enabled TINYINT NOT NULL DEFAULT 1,
 CONSTRAINT fk_interaction_component FOREIGN KEY (component_id) REFERENCES pixel_component(id) ON DELETE SET NULL,
 CONSTRAINT ck_interaction_duration CHECK (duration_ms IS NULL OR duration_ms BETWEEN 100 AND 300000),
 INDEX idx_interaction_type (type), INDEX idx_interaction_component (component_id)
);

-- M4: dual form and user-authored persona (V20)
ALTER TABLE pet ADD COLUMN form VARCHAR(16) NOT NULL DEFAULT 'WHALE', ADD COLUMN appearance_json JSON NULL, ADD COLUMN persona_json JSON NULL;
