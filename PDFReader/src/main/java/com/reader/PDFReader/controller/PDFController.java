package com.reader.PDFReader.controller;

import org.springframework.core.io.Resource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

import static org.springframework.ai.chat.memory.ChatMemory.CONVERSATION_ID;

@RestController
@RequestMapping("/pdf-doc")
public class PDFController {

    private final ChatClient chatClient;
    private final VectorStore vectorStore;

    @Value("classpath:prompts/systemDataPrompt.st")
    private Resource template;

    public PDFController(ChatClient chatClient, VectorStore vectorStore) {
        this.chatClient = chatClient;
        this.vectorStore = vectorStore;
    }

    @GetMapping("/read")
    public String processPDF(@RequestParam String prompt){

        SearchRequest searchRequest = SearchRequest.builder()
                .query(prompt)
                        .topK(3) // Retrieve top 3 elememts from the vector store
                .build();
        List<Document> semanticSearchDocuments = vectorStore.similaritySearch(searchRequest);

        /*List<String> finalResults = semanticSearchDocuments.stream()
                .map(Document::getText)
                .toList();*/

        List<String> finalResults = new ArrayList<>();
        for (Document semanticSearchDocument : semanticSearchDocuments) {
            String text = semanticSearchDocument.getText();
            finalResults.add(text);
        }

        String resultLLM = chatClient.prompt()
                .system(promptSystemSpec -> promptSystemSpec.text(template)
                        .param("documents",finalResults))
                .advisors(advisorSpec -> advisorSpec.param(CONVERSATION_ID, "Abhijit"))
                .user(prompt)
                .call()
                .content();

        return resultLLM;
    }
}
