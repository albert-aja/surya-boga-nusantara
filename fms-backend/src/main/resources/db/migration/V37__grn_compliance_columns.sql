-- Food pivot: record compliance flags raised when a receipt line was posted (comma-separated codes; null = none).
alter table proc.goods_receipt_line add column compliance_flags text;
