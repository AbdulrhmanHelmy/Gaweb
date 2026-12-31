package eg.gaweb.content;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/content")
class ContentController {
    private final ContentLibrary library;

    ContentController(ContentLibrary library) {
        this.library = library;
    }

    private ContentItem summary(ContentItem item) {
        if (item.editable() || !item.kind().equals("QUESTION") || item.parentId()==null
                || Boolean.TRUE.equals(item.data().get("reusable"))) return item;
        var data=new java.util.HashMap<>(item.data());
        data.remove("answers");
        data.remove("explanation");
        return new ContentItem(item.id(),item.kind(),item.title(),item.parentId(),item.language(),
            item.visibility(),item.published(),data,item.version(),false);
    }

    @GetMapping
    List<ContentItem> search(Principal actor, @RequestParam(defaultValue="") @Size(max=20) String kind,
        @RequestParam(defaultValue="") @Size(max=150) String q, @RequestParam(defaultValue="0") @Min(0) int page) {
        return library.search(actor.getName(),kind,q,page).stream().map(this::summary).toList();
    }

    @GetMapping("/{id}")
    ContentItem read(Principal actor, @PathVariable long id) {
        return summary(library.get(id,actor.getName()));
    }

    @PostMapping
    ContentItem create(Principal actor, @Valid @RequestBody ContentItem item) {
        ContentRules.require(item.id()==null);
        return library.save(item,actor.getName());
    }

    @PutMapping("/{id}")
    ContentItem update(Principal actor, @PathVariable long id, @Valid @RequestBody ContentItem item) {
        ContentRules.require(item.id()!=null && item.id()==id);
        return library.save(item,actor.getName());
    }

    @PostMapping("/{id}/copy")
    ContentItem copy(Principal actor, @PathVariable long id) {
        return library.copy(id,actor.getName());
    }

    @PostMapping("/import")
    List<ContentItem> importDrafts(Principal actor,@RequestBody @NotEmpty @Size(max=100) List<@NotNull @Valid ContentItem> items) {
        return library.importDrafts(items,actor.getName());
    }
    @PostMapping("/bulk")
    List<ContentItem> bulk(Principal actor, @RequestBody @NotEmpty @Size(max=100) List<@NotNull @Valid ContentItem> items) {
        return library.bulk(items,actor.getName());
    }

    record Grants(@NotNull @Size(max=100) List<@NotBlank @Email @Size(max=254) String> emails) {}

    @PutMapping("/{id}/access")
    void grant(Principal actor, @PathVariable long id, @Valid @RequestBody Grants grants) {
        library.grant(id,actor.getName(),grants.emails());
    }

    @GetMapping("/{id}/versions")
    List<ContentItem> history(Principal actor, @PathVariable long id, @RequestParam(defaultValue="0") @Min(0) int page) {
        return library.history(id,actor.getName(),page);
    }
}
