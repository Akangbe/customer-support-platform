package com.supportplatform.order;

import com.supportplatform.order.dto.PublicFormDtos;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** The public order form, NYSC or NERD. No session: the token in the path is the only credential. */
@RestController
@RequestMapping("/api/v1/public/forms/{token}")
public class PublicFormController {

    private final PublicFormService formService;

    public PublicFormController(PublicFormService formService) {
        this.formService = formService;
    }

    @GetMapping
    public PublicFormDtos.FormInfo get(@PathVariable String token) {
        return formService.info(token);
    }

    @PostMapping("/files")
    @ResponseStatus(HttpStatus.CREATED)
    public PublicFormDtos.UploadedFile upload(@PathVariable String token, @RequestParam("kind") OrderFileKind kind,
                                              @RequestParam("file") MultipartFile file) {
        return formService.upload(token, kind, file);
    }

    @PostMapping("/submit")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void submit(@PathVariable String token, @RequestBody PublicFormDtos.Submit input) {
        formService.submit(token, input);
    }
}
