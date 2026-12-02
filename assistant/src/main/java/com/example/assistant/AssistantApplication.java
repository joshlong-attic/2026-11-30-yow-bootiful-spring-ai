package com.example.assistant;

import org.springaicommunity.agent.tools.SkillsTool;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.session.advisor.SessionMemoryAdvisor;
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
    SecurityFilterChain securityFilterChain(HttpSecurity http) {
        return http
//                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .with(mcpClientOAuth2(), Customizer.withDefaults())
                .build();
    }

//    @Bean
    ApplicationRunner pgVectorInitialization(VectorStore vectorStore, DogRepository dogRepository) {
        return a -> {

            dogRepository.findAll().forEach(dog -> {
                var dogument = new Document("id: %s, name:  %s, description: %s".formatted(dog.id(),
                        dog.name(), dog.description()
                ));
                vectorStore.add(List.of(dogument));
            });
        };
    }

    @Bean
    QuestionAnswerAdvisor questionAnswerAdvisor(VectorStore vectorStore) {
        return QuestionAnswerAdvisor
                .builder(vectorStore)
                .promptTemplate(new PromptTemplate("""
                        {query}
                        
                        Context information is below, surrounded by ---------------------
                        
                        if there's no information, then consider skills or information in the prompt to answer it.
                        
                        ---------------------
                        {question_answer_context}
                        ---------------------
                        """))
                .build();
    }

    @Bean
    ToolCallback skillsTool() {
        return SkillsTool
                .builder()
                .addSkillsResource(new ClassPathResource("/META-INF/skills"))
                .build();
    }

    @Bean
    ChatClient chatClient(
            ChatClient.Builder builder,
            SessionRecallTools recallTools,
            SessionAdvisors.Builder advisorsBuilder,
            QuestionAnswerAdvisor qa,
            ToolCallback skillsTool,//
            ToolCallbackProvider mcpTools //
    ) {
        return builder
                .defaultSystem(
                        """
                                    you are an ai powered assistant to help people adopt an animal from Pooch Palace, 
                                    with locations in various cities including san francisco, tokyo, taipei, shanghai, new york, 
                                    london, auckland, singapore, paris, melbourne, brisbane, perth, and sydney.
                                    include whatever information you source from the skills.
                                """)
                .defaultTools(skillsTool, recallTools, mcpTools)
                .defaultAdvisors(a -> a.advisors(qa).advisors(advisorsBuilder.build()))
                .build();
    }

    @Bean
    SessionRecallTools sessionRecallTools(SessionService sessionService) {
        return SessionRecallTools.builder(sessionService).build();
    }

    @Bean
    SessionAdvisors.Builder sessionAdvisors(SessionService sessionService) {
        return SessionAdvisors
                .builder(sessionService)
                .compaction(new TurnCountTrigger(20),
                        WindowCompactionStrategy.builder().lastTurns(10).build());
    }

}

@Controller
@ResponseBody
class AssistantController {

    private final ChatClient chatClient;

    AssistantController(ChatClient chatClient) {
        this.chatClient = chatClient;
    }

    @GetMapping("/{user}/ask")
    String ask(@PathVariable String user, @RequestParam String question) {
        return this.chatClient
                .prompt(question)
                .advisors(a -> a.param(SessionMemoryAdvisor.SESSION_ID_CONTEXT_KEY, user))
                .call()
                .content();
        //     .entity(DogAdoptionSuggestion.class);
    }
}

record DogAdoptionSuggestion(int id, String name, String description) {
}

interface DogRepository extends ListCrudRepository<Dog, Integer> {
}

record Dog(@Id int id, String name, String description) {
}