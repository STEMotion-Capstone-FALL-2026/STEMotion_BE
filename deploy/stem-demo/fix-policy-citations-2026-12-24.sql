-- Corrects the places cited in the lesson templates of two STEM policies. Checked against the scanned letters on 24/12/2026:
--   Letter 3089/BGDĐT-GDTrH, section III.1.b: 8 steps of the engineering design process in 5 activities.
--   Letter 909/BGDĐT-GDTH, section II.2.a: the lesson follows the engineering design process; it lists no activities.
-- The old text cited sections and an "activity 2b" that do not exist. Run by hand, once; it changes two rows of stem_catalog only.
begin;
update stem_catalog set data = jsonb_set(data, '{lessonTemplate}', $template$[
 {
  "stepKey": "OPENING_PROBLEM",
  "label": "Xác định vấn đề thực tiễn",
  "sourceLocator": "Công văn 909/BGDĐT-GDTH mục II.2.a (tiến trình dựa trên quy trình thiết kế kỹ thuật)",
  "mappingNote": "Bước 1 của quy trình thiết kế kĩ thuật: xác định vấn đề (tên bước theo Công văn 3089 mục III.1.b)"
 },
 {
  "stepKey": "BACKGROUND_KNOWLEDGE",
  "label": "Nghiên cứu kiến thức nền",
  "sourceLocator": "Công văn 909/BGDĐT-GDTH mục II.2.a (tiến trình dựa trên quy trình thiết kế kỹ thuật)",
  "mappingNote": "Bước 2: nghiên cứu kiến thức nền (tên bước theo Công văn 3089 mục III.1.b)"
 },
 {
  "stepKey": "PROPOSE_SOLUTION",
  "label": "Đề xuất phương án thiết kế",
  "sourceLocator": "Công văn 909/BGDĐT-GDTH mục II.2.a (tiến trình dựa trên quy trình thiết kế kỹ thuật)",
  "mappingNote": "Bước 3: đề xuất các giải pháp (tên bước theo Công văn 3089 mục III.1.b)"
 },
 {
  "stepKey": "SELECT_SOLUTION",
  "label": "Lựa chọn tiêu chí và vật liệu",
  "sourceLocator": "Công văn 909/BGDĐT-GDTH mục II.2.a (tiến trình dựa trên quy trình thiết kế kỹ thuật)",
  "mappingNote": "Bước 4: lựa chọn giải pháp (tên bước theo Công văn 3089 mục III.1.b)"
 },
 {
  "stepKey": "BUILD_TEST",
  "label": "Chế tạo và thử nghiệm mẫu",
  "sourceLocator": "Công văn 909/BGDĐT-GDTH mục II.2.a (tiến trình dựa trên quy trình thiết kế kỹ thuật)",
  "mappingNote": "Bước 5 và 6: chế tạo mô hình; thử nghiệm và đánh giá (tên bước theo Công văn 3089 mục III.1.b)"
 },
 {
  "stepKey": "CLOSING_SHARE_REFLECT",
  "label": "Chia sẻ, đánh giá và cải tiến",
  "sourceLocator": "Công văn 909/BGDĐT-GDTH mục II.2.a (tiến trình dựa trên quy trình thiết kế kỹ thuật)",
  "mappingNote": "Bước 7 và 8: chia sẻ thảo luận; điều chỉnh thiết kế (tên bước theo Công văn 3089 mục III.1.b)"
 }
]$template$::jsonb)
 where id = '00000000-0000-0000-0000-000000000005' and logical_key = 'stem-policy-primary';
update stem_catalog set data = jsonb_set(data, '{lessonTemplate}', $template$[
 {
  "stepKey": "OPENING_PROBLEM",
  "label": "Xác định vấn đề hoặc yêu cầu kỹ thuật",
  "sourceLocator": "Công văn 3089/BGDĐT-GDTrH mục III.1.b",
  "mappingNote": "Hoạt động 1: xác định vấn đề hoặc yêu cầu chế tạo sản phẩm"
 },
 {
  "stepKey": "BACKGROUND_KNOWLEDGE",
  "label": "Nghiên cứu kiến thức nền và đề xuất giải pháp",
  "sourceLocator": "Công văn 3089/BGDĐT-GDTrH mục III.1.b",
  "mappingNote": "Hoạt động 2, phần nghiên cứu kiến thức nền"
 },
 {
  "stepKey": "PROPOSE_SOLUTION",
  "label": "Xây dựng bản thiết kế sơ bộ",
  "sourceLocator": "Công văn 3089/BGDĐT-GDTrH mục III.1.b",
  "mappingNote": "Hoạt động 2, phần đề xuất các giải pháp thiết kế"
 },
 {
  "stepKey": "SELECT_SOLUTION",
  "label": "Lựa chọn phương án và lập thiết kế chi tiết",
  "sourceLocator": "Công văn 3089/BGDĐT-GDTrH mục III.1.b",
  "mappingNote": "Hoạt động 3: trình bày, thảo luận và lựa chọn phương án thiết kế"
 },
 {
  "stepKey": "BUILD_TEST",
  "label": "Chế tạo mẫu thử và thử nghiệm kiểm chứng",
  "sourceLocator": "Công văn 3089/BGDĐT-GDTrH mục III.1.b",
  "mappingNote": "Hoạt động 4: chế tạo sản phẩm; thử nghiệm và đánh giá"
 },
 {
  "stepKey": "CLOSING_SHARE_REFLECT",
  "label": "Báo cáo kết quả, đánh giá và cải tiến",
  "sourceLocator": "Công văn 3089/BGDĐT-GDTrH mục III.1.b",
  "mappingNote": "Hoạt động 5: trình bày, thảo luận về sản phẩm; điều chỉnh thiết kế"
 }
]$template$::jsonb)
 where id = '00000000-0000-0000-0000-000000000010' and logical_key = 'stem-policy-lower-secondary';
-- expected: 2 rows, no old citation left
select id, logical_key, data->'lessonTemplate'->0->>'sourceLocator' as first_step, data::text ~ 'Mục II\.|Mục 2\.|Hoạt động 2b' as old_text_left
  from stem_catalog where kind = 'POLICY' order by logical_key;
commit;
