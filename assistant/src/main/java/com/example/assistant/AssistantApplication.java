package com.example.assistant;

import org.springaicommunity.agent.tools.SkillsTool;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.session.compaction.TurnCountTrigger;
import org.springframework.ai.session.compaction.WindowCompactionStrategy;
import org.springframework.ai.session.tool.SessionRecallTools;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.annotation.Id;
import org.springframework.data.repository.ListCrudRepository;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import java.util.List;

import static org.springaicommunity.mcp.security.client.sync.config.McpClientOAuth2Configurer.mcpClientOAuth2;

@SpringBootApplication
public class AssistantApplication {

    public static void main(String[] args) {
        SpringApplication.run(AssistantApplication.class, args);
    }

    @Bean
    SessionRecallTools sessionRecallTools(SessionService sessionService) {
        return SessionRecallTools.builder(sessionService).build();
    }

    @Bean
    SessionAdvisors.Builder sessionAdvisors(SessionService sessionService) {
        return SessionAdvisors //
                .builder(sessionService) //
                .compaction( //
                        new TurnCountTrigger(40),
                        WindowCompactionStrategy.builder().lastTurns(20).build()
                );
    }

    //    @Bean
    ApplicationRunner pgVectorInitialzation(VectorStore vectorStore,
                                            DogRepository repository) {
        return _ -> repository
                .findAll()
                .forEach(dog -> {
                    var dogument = new Document("id: %s, name: %s, description: %s".formatted(
                            dog.id(), dog.name(), dog.description()
                    ));
                    vectorStore.add(List.of(dogument));
                });
    }

    @Bean
    ToolCallback skillsTool() {
        return SkillsTool
                .builder()
                .addSkillsResource(new ClassPathResource("/META-INF/skills"))
                .build();
    }


    @Bean
    QuestionAnswerAdvisor questionAnswerAdvisor(VectorStore vectorStore) {
        return QuestionAnswerAdvisor
                .builder(vectorStore)
                .promptTemplate(new PromptTemplate(
                        """
                                {query}
                                
                                Context information is below, surrounded by ---------------------
                                
                                if there's no information, then consider skills or information in the prompt to answer it.
                                
                                ---------------------
                                {question_answer_context}
                                ---------------------       
                                """
                ))
                .build();
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) {
        return http
                .authorizeHttpRequests(a->a.anyRequest().permitAll())
                .with(mcpClientOAuth2())
                .build();
    }

    @Bean
    ChatClient chatClient(
            ToolCallbackProvider scheduler,
            QuestionAnswerAdvisor qa,
            SessionRecallTools sessionRecallTools,
            SessionAdvisors.Builder sessionAdvisorsBuilder,
            ToolCallback skillsTool,
            ChatClient.Builder builder) {
        return builder
                .defaultTools(skillsTool, scheduler, sessionRecallTools)
                .defaultAdvisors(a -> a.advisors(sessionAdvisorsBuilder.build()).advisors(qa))
                .defaultSystem("""
                        you are an ai powered assistant to help people adopt an animal from Pooch Palace,\s
                        with locations in various cities including san francisco, tokyo, taipei, shanghai, new york, 
                        london, auckland, singapore, paris, melbourne, brisbane, perth, and sydney.
                        include whatever information you source from the skills.
                        """)
                .build();
    }

}

@Controller
@ResponseBody
class AssistantController {

    private final ChatClient ai;

    AssistantController(ChatClient ai) {
        this.ai = ai;
    }

    @GetMapping("/{user}/ask")
    String ask(
            @PathVariable String user,
            @RequestParam String question) {
        return this.ai
                .prompt(question)
                .advisors(a -> a
                        .param(SessionRecallTools.SESSION_ID_CONTEXT_KEY, user))
                .call()
                .content();
//                .entity(DogAdoptionSuggestion.class);
    }
}

// look mom no lombok!
record Dog(@Id int id, String name, String description) {
}

interface DogRepository extends ListCrudRepository<Dog, Integer> {
}

record DogAdoptionSuggestion(int id) {
}
//
//@Service
//class Scheduler {
//
//    @Tool(description = "schedule an appoitment to pick up or adopt a dog from a Pooch Palace location")
//    Instant schedule(@ToolParam int dogId) {
//        var i = Instant
//                .now()
//                .plus(3, ChronoUnit.DAYS);
//        IO.println("scheduling " + dogId + " for " + i);
//        return i;
//    }
//}