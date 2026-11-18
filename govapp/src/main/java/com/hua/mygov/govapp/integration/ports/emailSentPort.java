package com.hua.mygov.govapp.integration.ports;

public interface emailSentPort {
    void sendEmail(String email,int verificationCode );//   note  kane  genrate  τo  code
}
