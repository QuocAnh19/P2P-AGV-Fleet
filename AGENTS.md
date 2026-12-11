Dự án: Java 21 + Netty + JavaFX, điều phối đội AGV P2P. Đây là đồ án đang chạy.

LUẬT BẮT BUỘC
1. Chỉ sửa đúng lỗi được giao, trong đúng các file được phép (file test mới trong src/test luôn được phép). Cần sửa file khác thì dừng lại hỏi tôi.
2. Không refactor, không đổi tên, không format lại, không nâng phiên bản thư viện, không đổi pom.xml. Ngoại lệ duy nhất: được tách một đoạn logic nhỏ thành hàm package-private để viết test, giữ nguyên hành vi, và phải nói rõ trong báo cáo.
3. Không đổi định dạng gói tin, header 36 byte, Opcode, public API nếu chưa được đồng ý.
4. Không xóa, tắt hay nới lỏng test đang có.
5. Trước khi sửa: đọc code liên quan, nêu nguyên nhân gốc (file, dòng), viết test tái hiện và chạy cho thấy test ĐỎ.
6. Sửa ít dòng nhất có thể, chạy lại test đó, rồi chạy mvn clean test.
7. Sau cùng báo cáo: file đã đổi, lý do từng thay đổi, kết quả test, rủi ro còn lại.
8. Không chắc thì nói không chắc. Không bịa kết quả chạy.
9. mvn test ghi đè docs/benchmarks: khôi phục các file đó sau khi chạy.
10. Không tự git commit, git reset hay git push.
11. Trả lời bằng tiếng Việt.