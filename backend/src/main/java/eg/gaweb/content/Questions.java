package eg.gaweb.content;

import jakarta.validation.Valid;
import java.security.Principal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/questions")
class Questions {
    private final Topics topics;

    Questions(Topics topics) { this.topics=topics; }

    @PutMapping("/{id}")
    Topics.Question edit(Principal actor,@PathVariable long id,@Valid @RequestBody Topics.QuestionInput input) {
        return topics.edit(actor,id,input);
    }

    @DeleteMapping("/{id}")
    void archive(Principal actor,@PathVariable long id,@RequestParam int version) {
        topics.archiveItem(id,actor.getName(),"QUESTION",version);
    }

    @PostMapping("/{id}/transfer")
    Topics.Question transfer(Principal actor,@PathVariable long id,@Valid @RequestBody Topics.Transfer input) {
        return topics.transfer(actor,id,input.destinationId(),input.version(),Boolean.TRUE.equals(input.copy()));
    }
}
