package com.reader.PDFReader.config;

import jakarta.annotation.PostConstruct;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.Resource;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration
public class PDFLoader {

    private final VectorStore vectorStore;

    @Value("classpath:RelievingLetter.pdf")
    Resource resource ;

    private static final String DOCUMENT_ID =
            "relieving-letter-001";

    public PDFLoader(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    @PostConstruct
    public void loadPDFOnStartup(){

        // 1. Extract PDF content
        TikaDocumentReader reader =
                new TikaDocumentReader(resource);

        List<Document> documents = reader.get();

        // 2. Add metadata to each document
        for (Document document : documents) {
            document.getMetadata().put(
                    "documentId", DOCUMENT_ID);

            document.getMetadata().put(
                    "filename", "RelievingLetter.pdf");
        }

        // 3. Split extracted text into chunks
        TokenTextSplitter tokenSplitter = TokenTextSplitter.builder()
                .withChunkSize(25)
                .withMaxNumChunks(150)
                .build();
        List<Document> docChunks = tokenSplitter.split(documents);

        // 4. Store fresh chunks in Qdrant
        vectorStore.add(docChunks);

        System.out.println(
                "PDF successfully indexed in Qdrant. Chunks: "
                        + docChunks.size());

    }

    @Bean
    public ChatClient chatClient(ChatClient.Builder builder) {
        return builder.build();
    }

}
