-- HM World v4 Migration: Human-like 3D Avatar facial shape & eye color fields
ALTER TABLE avatar_settings ADD COLUMN face_style_index INTEGER NOT NULL DEFAULT 0;
ALTER TABLE avatar_settings ADD COLUMN eye_color_hex INTEGER NOT NULL DEFAULT 4281212438;
