# Clean code: quyết định và bài học từ Ecommerce

Cập nhật: 2026-12-10. Phạm vi: các đợt review và cleanup Brand trong Phase 6, cùng đợt rà soát Category, Variant Option/Value và Shop của Phase 6.4.

Tài liệu này ghi lại lý do ra quyết định và ví dụ để tham khảo khi hướng dẫn AI ở dự án khác. Đây không phải một kiến trúc mẫu bắt buộc. Quy tắc canonical của repository nằm ở [engineering conventions](conventions.md), [code organization](code-organization.md), [persistence](persistence.md) và [testing](testing.md). Các mục **Đã áp dụng** là ví dụ trong code hiện tại; **Chưa áp dụng** là giới hạn rõ ràng, không phải việc đã hoàn tất.

## 1. Code đúng chưa đủ; độ phức tạp phải có giá trị

Một đoạn code có thể đúng, đủ test và đúng pattern nhưng vẫn không đáng tồn tại. Mỗi lớp, helper hoặc cơ chế tùy biến phải giải thích được:

- Nó giải quyết yêu cầu hay rủi ro cụ thể nào đang có?
- Framework hoặc code hiện tại đã xử lý được chưa?
- Nếu bỏ nó đi, dự án mất điều gì có ý nghĩa?

Nếu không trả lời rõ, ưu tiên không thêm. Không dùng “clean architecture”, “best practice” hoặc “sau này dễ mở rộng” thay cho lý do cụ thể. Đánh giá cả công sức đọc, lần theo luồng, sửa và kiểm chứng; không chỉ số dòng code. Review cả sự cần thiết lẫn tính nhất quán với feature đang có; không sao chép Brand máy móc.

**Bài học thực tế:** AI đã quá ưu tiên giữ mọi khác biệt nhỏ của implementation cũ, rồi thêm cơ chế và test để bảo vệ chúng. Đợt refactor Brand ngày 2026-12-10 bỏ các input/filter/page trung gian và binding tùy biến thay vì tiếp tục bảo vệ chúng.

## 2. Dùng framework trước khi tự viết

**Đã áp dụng:** bỏ validation thủ công và việc bọc lỗi validation thành `BrandException`. Khai báo constraint trên input và dùng validation của framework; lỗi cấu trúc input khác với lỗi nghiệp vụ.

Validate cấu trúc input một lần tại boundary nhận dữ liệu: controller cho HTTP, consumer cho message, tương tự với CLI/job. Đã bỏ `@Validated` và `@NotNull @Valid` trên tham số `BrandService`; không giữ validation lặp để phòng caller giả định. Ví dụ: dùng constraint có sẵn cho bắt buộc, độ dài, min/max; không viết lại vòng kiểm tra tương đương trong service. Chỉ tạo validator riêng khi constraint có sẵn không diễn đạt được yêu cầu.

Nếu gặp `@SuppressWarnings("unchecked")`, sửa nguồn kiểu dữ liệu hoặc cơ chế chuyển đổi để loại cast không an toàn; không chuyển suppression sang helper khác hoặc tắt cảnh báo rộng hơn. Ví dụ hiện có: đọc session token JSON trực tiếp thành `TokenDocument` có kiểu.

Service vẫn xử lý các quy tắc như version hiện tại, quan hệ giữa các trường, trạng thái tài nguyên và xung đột dữ liệu. Không chuyển những quy tắc này thành annotation chỉ để service ngắn hơn.

**Đã gỡ sau review:** `BrandController.bindEnums` từng được thêm để từ chối cả chuỗi rỗng và khoảng trắng quanh enum. Chủ dự án không thấy giá trị tương xứng của phần tùy biến này. Status/visibility hiện dùng binding mặc định: query rỗng là không lọc, khoảng trắng quanh giá trị hợp lệ được chấp nhận; giá trị không thuộc enum vẫn bị từ chối.

Sort giữ chuỗi API `name|createdAt|updatedAt` và `asc|desc`, validation bằng `@Pattern`, rồi chọn field SQL từ danh sách cố định. Hai enum/parser chỉ dành cho sort được bỏ; không đưa chuỗi từ request vào SQL động.

Với query binding, dùng `@Valid @ModelAttribute` và đặt default cùng constraint trên query model. Dùng kiểu boxed cho tham số có thể bị bỏ qua; compact constructor áp dụng default rõ ràng, ví dụ `rootsOnly == null ? false : rootsOnly`. Nhờ vậy request không truyền query vẫn hợp lệ mà không nhầm giá trị thiếu với lỗi binding. Giữ nguyên cách xử lý blank, `trim`/`strip`, NFC và giới hạn Unicode code point riêng theo từng input; không dùng một binder toàn cục để âm thầm đổi hợp đồng.

## 3. Normalize trước validation khi quy tắc áp dụng trên giá trị chuẩn hóa

**Đã áp dụng:** tên Brand được trim và normalize Unicode trước khi kiểm tra giới hạn; chuỗi tùy chọn giữ đúng quy tắc null/rỗng đã có. `TextNormalization` thay `BrandText` để tái sử dụng cơ chế xử lý chuỗi.

Chỉ normalize những trường có nhu cầu rõ. Không trim toàn bộ input bằng một cơ chế toàn cục: mật khẩu, nội dung tự do hoặc chữ ký có thể cần giữ nguyên dữ liệu.

Helper dùng chung không tự quyết định nghiệp vụ. Việc trường nào trim, chuỗi rỗng thành null hay giữ nguyên vẫn thuộc input/use case tương ứng. Không normalize và validate lặp lại qua nhiều lớp chỉ vì mỗi lớp có một DTO riêng.

## 4. Enum và constants thay cho các tập giá trị, giới hạn bị lặp

**Đã áp dụng:** enum cho status, visibility và logo action của Brand; `BrandLimits` cho các giới hạn được dùng ở nhiều nơi; slug pattern có một nguồn dùng chung. Sort dùng chuỗi có constraint như giải thích ở trên; không phải tập giá trị nhỏ nào cũng cần thêm một kiểu và parser riêng.

Status (`ACTIVE/INACTIVE`) và Visibility (`PUBLIC/PRIVATE`) hiện dùng chung trong `shared/model`, thay các enum Brand và Category trùng nhau. Category/Option/Shop giữ nguyên hợp đồng string hiện có và dùng giá trị chung cho các kiểm tra tương ứng. Không gộp trạng thái Shop (`PENDING/ACTIVE`) vào Status: giống một tên giá trị chưa có nghĩa là cùng vòng đời.

Mục tiêu là sửa đúng một nơi và có type rõ ràng. Không biến mọi literal thành constant hay tạo một file cho từng giá trị dùng một lần. Việc thêm parser/serializer cho enum phải có lý do về hợp đồng dữ liệu, không phải nghi thức bắt buộc.

## 5. Không tạo các cặp lớp chỉ vì một sơ đồ kiến trúc

**Đã giữ:** service cụ thể, không tạo cặp `BrandService`/`BrandServiceImpl` khi chỉ có một implementation và không có boundary cần thay thế.

Interface phù hợp khi nó biểu diễn một hợp đồng thực sự: tích hợp ngoài, nhiều implementation hoặc ranh giới mà bên gọi cần độc lập. Khả năng mock tự nó không buộc mọi class phải có interface.

**Đã gộp:** `BrandCreateRequest` và `BrandUpdateRequest` là input duy nhất cho controller và service, đặt trong `application/model` và không phụ thuộc HTTP. Bỏ hai DTO web trùng lặp và mapping sang Command; normalization/defaults/constraints khai báo một lần. Controller thực thi constraints; service không validate lặp. Cách làm này đã được áp dụng cho Category, Variant Option/Value và Shop ở Phase 6.4: query/input đi thẳng qua các lớp khi mang cùng một ý nghĩa, và page wrapper trung gian bị bỏ khi chỉ bọc `Page`.

Vị trí kiểu input theo trách nhiệm, không theo một luật “mọi record phải public” hay “mọi input phải nằm cạnh controller”. Kiểu được controller và service dùng chung thuộc application model. Record con chỉ giữ trong input cha khi nó thật sự là một phần cấu trúc của request, ví dụ các thao tác batch. Không tạo thêm kiểu chỉ để giống Brand. `VariantOptionCodeRequest` vẫn là abstract input dùng chung vì phân biệt code bị bỏ qua (cấp tự động) với code được gửi rõ ràng; đây là khác biệt có ý nghĩa trong hợp đồng.

**Còn nguyên tắc, chưa phải chỉ thị dùng thư viện:** ưu tiên constraint và binding có sẵn của framework; dùng Lombok có chọn lọc khi giảm boilerplate mà vẫn làm luồng dữ liệu rõ. Xem [conventions về validation](conventions.md#input-validation-and-normalization) và [quy tắc Lombok](conventions.md#lombok) để biết quy tắc canonical. Không thêm dependency, validator, annotation processor hoặc Lombok vào một feature chỉ để đồng bộ hình thức.

**Ví dụ đã áp dụng ở Phase 6.4:** dùng `@RequiredArgsConstructor` cho service, repository và controller khi constructor chỉ gán các dependency `final`. Giữ constructor tường minh khi nó thiết lập state hoặc thể hiện invariant; record vốn đã có constructor/accessor và entity có accessor mang ngữ nghĩa riêng thì không cần Lombok chỉ để đồng bộ hình thức. Đây là ví dụ áp dụng Lombok chọn lọc, không phải yêu cầu mọi class phải có annotation Lombok.

Trong Java source, import kiểu thông thường rồi dùng tên lớp ngắn khi không có xung đột tên. Chỉ viết tên đầy đủ package tại chỗ khi cần phân biệt hai kiểu trùng tên hoặc có lý do đọc hiểu cụ thể; không dùng nó thay import một cách tùy tiện. Ở Phase 6.4, các tham chiếu đầy đủ package nhưng không cần phân biệt đã được đổi sang import.

Query repository nhận thẳng `BrandListQuery` và trả `Page<BrandData>`; service dùng `Page.map(BrandView::from)`. Bỏ `BrandFilter` và `BrandPageData`. Giữ `BrandData`/`BrandView` vì một bên là kết quả persistence, một bên là projection API có `effectivelyVisible`; không trả JPA entity ra HTTP.

## 6. Mapping đơn giản đặt gần kiểu dữ liệu sở hữu nó

**Đã áp dụng:** `BrandView.from(BrandData)` thay helper mapping trong service; `BrandEntity` nhận dữ liệu cập nhật và cung cấp `toData()`. Bỏ record trung gian `BrandDataValues` cùng các helper repository chỉ để chuyển đổi qua record đó.

Không cần một lớp mapper riêng cho vài phép gán trực tiếp. Khi mapping có xử lý phức tạp hoặc cần dependency, đánh giá lại theo nhu cầu đó.

Private method không phải vấn đề tự thân. Giữ nó nếu tên hàm diễn đạt được một bước có ý nghĩa hoặc tránh lặp logic. Không tách một dòng thành hàm chỉ để giảm độ dài của hàm gọi.

## 7. Chia sẻ cơ chế giống nhau; giữ chính sách khác nhau

**Đã áp dụng:** Brand và Category dùng chung cơ chế tạo slug: xử lý dấu tiếng Việt, chuyển chữ thường, thay ký tự và cắt độ dài. Brand vẫn giữ giới hạn 100 ký tự và cách tìm suffix khi trùng; Category giữ giới hạn 200 ký tự và chính sách của nó.

Tương tự, các controller Ecommerce dùng chung `PageResponse<T>`, `SlugSuggestionResponse` và cách lấy actor. Chính sách `no-store` áp dụng cho API được cấu hình tập trung thay vì lặp private helper ở từng controller.

Không suy ra rằng mọi module tương lai phải dùng chung toàn bộ policy. Trước khi gộp, so sánh hành vi và caller thực tế. Tránh `CommonUtils`, base controller/service hoặc nhiều tầng tùy chọn cho những nhu cầu chưa tồn tại.

## 8. Exception dùng chung, mã lỗi có chủ sở hữu

**Đã áp dụng:** một `BusinessException` dùng trong Ecommerce, với mã lỗi có kiểu do từng feature sở hữu và HTTP mapping tập trung. Bỏ các exception theo module có cùng cơ chế. `BAD_REQUEST` và `VALIDATION_FAILED` thuộc `CommonError`, không thuộc enum lỗi Brand/Category/Shop/Option; mã lỗi nghiệp vụ riêng vẫn thuộc feature.

Không bọc exception chuẩn của framework chỉ để đổi tên theo module. BrandJpaRepository đã bỏ các catch đổi exception optimistic-lock thành BusinessException: HTTP handler hiện có xử lý được exception chuẩn. Kiểm tra version phát hiện chủ động vẫn giữ mã nghiệp vụ. Chỉ chuyển đổi khi cần một ngữ nghĩa mà caller/HTTP contract thực sự sử dụng. Exception bảo mật/giao thức vẫn có thể cần kiểu riêng.

Khi gộp exception, giữ nguyên các nhánh phục hồi quan trọng: ví dụ Category chỉ retry đúng lỗi xung đột cấu trúc, không retry mọi `BusinessException`. Không dùng message tự do làm điều kiện nghiệp vụ.

Logging tại error boundary dùng SLF4J: lỗi nghiệp vụ dự kiến ở DEBUG, operation không khả dụng ở WARN, lỗi bất ngờ ở ERROR với loại lỗi và vị trí stack/cause. Không log message exception thô, input, SQL hoặc query string. Test phải chứng minh có chẩn đoán hữu ích mà không lộ dữ liệu.

ApiProblems dùng ProblemDetail/Jackson có sẵn cho cả security filter, không dựng lại JSON bằng Map. Giữ handler hiện tại cho mapping constraint database và khác biệt mã lỗi giữa các module; chưa thêm một framework xử lý lỗi mới để làm file ngắn hơn.

## 9. Độ phức tạp cần thiết phải gắn với yêu cầu cụ thể

**Nguyên tắc:** chọn JPA hoặc jOOQ theo trách nhiệm của use case, như mô tả trong [persistence](persistence.md); không áp dụng quy tắc “JPA ghi/jOOQ đọc”. JPA phù hợp với entity lifecycle, CRUD và truy vấn đơn giản. jOOQ phù hợp khi làm rõ projection/quan hệ, lọc phức tạp, aggregation hoặc mutation/CAS.

**Ví dụ đã áp dụng:** Category dùng JPA cho vòng đời và thao tác entity đơn giản, jOOQ cho danh sách/projection và thao tác cấu trúc quan hệ. Variant Option và Shop dùng jOOQ cho truy vấn quan hệ và mutation/CAS phù hợp; không thêm JPA entity chỉ để mỗi feature có cả hai công nghệ. Khi phối hợp trong một transaction, giữ flush, version và managed state theo [quy tắc persistence](persistence.md).

Đây là các ví dụ của dự án này, không phải lựa chọn mặc định cho mọi CRUD. Dự án khác có thể chỉ cần một Spring Data repository. Khi đơn giản hóa, không xóa các cơ chế chống mất dữ liệu để giảm số lớp.

Phân trang, mã lỗi và giá trị sort có consumer thực tế. Nếu muốn thay đổi hợp đồng để đơn giản hơn, nêu tác động và xin thống nhất phạm vi; không âm thầm đổi API. Multicolumn sorting chưa được triển khai trong đợt cleanup này.

## 10. Test theo rủi ro, không theo số class hay thư viện

**Đã áp dụng:** bỏ fixture chỉ chứng minh Lombok sinh getter và một số kiểm tra migration/JDBC trùng lặp. Giữ kiểm tra trộn JPA/jOOQ trong transaction, nâng cấp dữ liệu, quyền truy cập và những hành vi nghiệp vụ quan trọng.

Giữ nguyên fixtures kiểm tra race và lock: barrier phải tiếp tục chứng minh request đã đến điểm chờ, còn assertion phải kiểm tra kết quả cạnh tranh và trạng thái cuối. Khi SQL framework đổi cách render identifier (ví dụ schema-qualified hoặc quoted names của jOOQ), cập nhật matcher để nhận diện SQL mới; không bỏ test hoặc tăng timeout để che lỗi phối hợp.

Test hạ tầng vẫn có giá trị khi nó chứng minh cách dự án tích hợp các thành phần, bảo vệ dữ liệu hoặc bắt lỗi đã xảy ra. “Không test thư viện” không có nghĩa bỏ mọi integration test hoặc migration test.

Không thêm test cho mỗi helper, từng phép mapping hoặc chi tiết framework mặc định. Một test bảo vệ yêu cầu không cần thiết cũng làm yêu cầu đó đắt hơn để gỡ bỏ. Review cả giá trị của hành vi đang được test.

## 11. Tham khảo YAS về cách viết trực tiếp

Các ví dụ đã đối chiếu trong [YAS](https://github.com/nashtech-garage/yas):

- [BrandPostVm](https://github.com/nashtech-garage/yas/blob/main/product/src/main/java/com/yas/product/viewmodel/brand/BrandPostVm.java): validation bằng annotation và mapping ngắn ngay trên record.
- [BrandService](https://github.com/nashtech-garage/yas/blob/main/product/src/main/java/com/yas/product/service/BrandService.java): service cụ thể gọi repository và xử lý nghiệp vụ trực tiếp.
- [BrandRepository](https://github.com/nashtech-garage/yas/blob/main/product/src/main/java/com/yas/product/repository/BrandRepository.java): tận dụng Spring Data và chỉ thêm query cần dùng.

Đối chiếu thêm [Spring Petclinic microservices PetResource](https://github.com/spring-petclinic/spring-petclinic-microservices/blob/main/spring-petclinic-customers-service/src/main/java/org/springframework/samples/petclinic/customers/web/PetResource.java): nhận request được validate và xử lý trực tiếp, không thêm Command chỉ để sao chép dữ liệu. Dự án này vẫn giữ service và ranh giới persistence đã được duyệt.

Việc bỏ unchecked cast ở `SessionAuthorizedClientRepository` là ví dụ implementation cụ thể, không phải lý do để thay đổi BFF trong các feature khác.

Học cách diễn đạt nhu cầu bằng ít cơ chế hơn. Không sao chép nguyên kiến trúc, quy tắc nghiệp vụ hoặc lựa chọn bảo mật của một dự án mẫu; các nguồn trên là ví dụ đã đọc, không phải đánh giá toàn bộ YAS.

## 12. Đoạn hướng dẫn có thể dùng cho AI ở dự án khác

> Ưu tiên code trực tiếp, dễ đọc và dùng hành vi chuẩn của framework. Trước khi thêm class, interface, DTO, helper, validator hoặc tùy biến framework, hãy chỉ ra yêu cầu/rủi ro hiện có mà nó giải quyết và tại sao cách sẵn có không đủ. Nếu không có lợi ích cụ thể, đừng thêm. Không mặc định áp dụng nhiều tầng, cặp interface/implementation hay Request/Command cho mọi CRUD. Chia sẻ phần đã có nhu cầu dùng chung, giữ riêng chính sách nghiệp vụ khác nhau. Validate input tại boundary nhận dữ liệu (controller/consumer/CLI), không lặp lại ở service chỉ để dự phòng caller tương lai. Không hy sinh bảo mật, transaction, concurrency và tính toàn vẹn dữ liệu. Test những hành vi và rủi ro quan trọng; không test lại thư viện hoặc cấu trúc code chỉ để có coverage. Khi review, hỏi cả “code này có cần tồn tại không?”. Phân biệt rõ đề xuất với phần đã triển khai và báo tác động trước khi thay đổi hợp đồng.

Khi mang đoạn này sang repository khác, đọc yêu cầu và conventions của repository đó trước. Đây là tiêu chí ra quyết định, không phải quyền tự sửa toàn bộ codebase.
