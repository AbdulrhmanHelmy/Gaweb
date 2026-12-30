package eg.gaweb.content;

import jakarta.validation.constraints.*;
import java.util.Map;

public record ContentItem(Long id,
    @NotNull @Pattern(regexp="CURRICULUM|BANK|FOLDER|QUESTION|QUIZ") String kind,
    @NotBlank @Size(max=1000) String title,
    @Positive Long parentId,
    @NotNull @Pattern(regexp="ar|en") String language,
    @NotNull @Pattern(regexp="PUBLIC|PRIVATE|UNLISTED|RESTRICTED") String visibility,
    boolean published,
    @NotNull @Size(max=40) Map<String,Object> data,
    int version, boolean editable) {

    ContentItem copyDraft() {
        return new ContentItem(null,kind,title,null,language,"PRIVATE",false,data,0,true);
    }
}
